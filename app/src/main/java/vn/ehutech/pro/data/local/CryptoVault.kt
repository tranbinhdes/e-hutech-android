package vn.ehutech.pro.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import vn.ehutech.pro.data.model.HutechCampuses
import vn.ehutech.pro.data.model.ReminderSettings
import vn.ehutech.pro.data.model.SavedAccount
import vn.ehutech.pro.data.model.Sv5tEvidence
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Lưu trữ cục bộ cho eHutech Pro.
 * - Hồ sơ tài khoản (`accounts_enc`) mã hóa bắt buộc (fail-closed) bằng Android Keystore (AES-256-GCM),
 *   không có fallback ghi Base64 plaintext khi Keystore/Cipher lỗi.
 * - Dữ liệu legacy Base64 cũ (nếu có) chỉ được đọc để tương thích và chỉ nâng cấp lên `gcm:` sau khi
 *   mã hóa AES-GCM thành công và commit đồng bộ; nếu lỗi, dữ liệu cũ được giữ nguyên để tránh mất dữ liệu.
 * - Các khóa cache học tập/ghi chú/cài đặt khác lưu cục bộ trong SharedPreferences riêng của ứng dụng
 *   (không mã hóa riêng).
 */
class VaultEncryptionException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

internal interface VaultBase64Codec {
    fun encode(bytes: ByteArray): String
    fun decode(text: String): ByteArray
}

internal enum class VaultDecryptOrigin {
    EMPTY,
    AUTHENTICATED_GCM,
    LEGACY_BASE64,
    FAILED,
}

internal data class VaultDecryptResult(
    val plainText: String,
    val origin: VaultDecryptOrigin,
)

internal sealed class VaultStoreLoadResult {
    object Absent : VaultStoreLoadResult()
    data class Loaded(val payload: String, val origin: VaultDecryptOrigin) : VaultStoreLoadResult()
    data class Unreadable(val reason: String) : VaultStoreLoadResult()
}

internal interface VaultRawStore {
    fun read(): String?
    fun writeAtomic(value: String): Boolean
}

/**
 * Pure-JVM testable stateful account-blob coordinator shared under a process-wide lock.
 * Distinguishes ABSENT vs UNREADABLE/CORRUPT, refuses any mutation when unreadable or after
 * an unverified commit failure, and never migrates over a newer authenticated GCM write.
 */
internal class VaultAccountStoreCoordinator(
    private val store: VaultRawStore,
    private val keyProvider: () -> SecretKey,
    private val codec: VaultBase64Codec,
    private val lock: Any,
    private val isValidPayload: (String) -> Boolean,
    private val inconsistentFlag: java.util.concurrent.atomic.AtomicBoolean = java.util.concurrent.atomic.AtomicBoolean(false),
) {
    fun isInconsistent(): Boolean = inconsistentFlag.get()

    fun load(): VaultStoreLoadResult = synchronized(lock) {
        if (inconsistentFlag.get()) {
            return VaultStoreLoadResult.Unreadable("Account store inconsistent after prior commit failure")
        }
        val raw = store.read()
        if (raw.isNullOrEmpty()) {
            return VaultStoreLoadResult.Absent
        }
        val decoded = VaultCryptoEngine.decryptWithOrigin(raw, keyProvider, codec)
        if (decoded.origin == VaultDecryptOrigin.FAILED || decoded.plainText.isBlank() || !isValidPayload(decoded.plainText)) {
            return VaultStoreLoadResult.Unreadable("Account store unreadable or malformed")
        }
        if (decoded.origin == VaultDecryptOrigin.LEGACY_BASE64) {
            val migrated = runCatching { VaultCryptoEngine.encryptStrict(decoded.plainText, keyProvider, codec) }.getOrNull()
            if (!migrated.isNullOrBlank() && migrated.startsWith(VaultCryptoEngine.GCM_PREFIX)) {
                // Re-check under the same process-wide lock before migrating: never overwrite a newer GCM write
                val currentRaw = store.read()
                if (currentRaw == raw) {
                    val committed = runCatching { store.writeAtomic(migrated) }.getOrDefault(false)
                    if (committed) {
                        return VaultStoreLoadResult.Loaded(decoded.plainText, VaultDecryptOrigin.AUTHENTICATED_GCM)
                    }
                    // Commit returned false: in-memory prefs may already hold migrated value; attempt verified rollback
                    val rolledBack = runCatching { store.writeAtomic(raw) }.getOrDefault(false)
                    if (!rolledBack || store.read() != raw) {
                        inconsistentFlag.set(true)
                        return VaultStoreLoadResult.Unreadable("Legacy migration commit and rollback failed")
                    }
                }
            }
            return VaultStoreLoadResult.Loaded(decoded.plainText, VaultDecryptOrigin.LEGACY_BASE64)
        }
        return VaultStoreLoadResult.Loaded(decoded.plainText, decoded.origin)
    }

    /**
     * Atomically loads current state under process-wide lock, refuses mutation if UNREADABLE or
     * inconsistent, encrypts new payload fail-closed, and commits atomically.
     */
    fun mutate(transform: (currentPayloadOrNull: String?) -> String) = synchronized(lock) {
        val current = load()
        if (inconsistentFlag.get()) {
            throw VaultEncryptionException("Account store poisoned after prior commit failure; refusing write")
        }
        val basePayload: String? = when (current) {
            is VaultStoreLoadResult.Absent -> null
            is VaultStoreLoadResult.Loaded -> current.payload
            is VaultStoreLoadResult.Unreadable -> {
                throw VaultEncryptionException("Account store unreadable; refusing to overwrite existing data")
            }
        }
        val nextPayload = transform(basePayload)
        if (!isValidPayload(nextPayload)) {
            throw VaultEncryptionException("Refusing to persist malformed account payload")
        }
        val previousRaw = store.read()
        val encrypted = VaultCryptoEngine.encryptStrict(nextPayload, keyProvider, codec)
        val committed = runCatching { store.writeAtomic(encrypted) }.getOrDefault(false)
        if (!committed) {
            // SharedPreferences.commit()=false may have updated in-memory state before disk flush failed.
            // Attempt verified rollback to previous snapshot; if rollback cannot be verified, block writes.
            val rolledBack = if (previousRaw != null) {
                runCatching { store.writeAtomic(previousRaw) }.getOrDefault(false) && store.read() == previousRaw
            } else {
                false
            }
            if (!rolledBack) {
                inconsistentFlag.set(true)
            }
            throw VaultEncryptionException("Failed to commit encrypted account store")
        }
    }
}

internal object VaultCryptoEngine {
    const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val GCM_IV_LEN = 12
    const val GCM_TAG_BITS = 128
    const val GCM_PREFIX = "gcm:"

    fun encryptStrict(
        plainText: String,
        keyProvider: () -> SecretKey,
        codec: VaultBase64Codec,
    ): String {
        if (plainText.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
            val iv = cipher.iv
            if (iv == null || iv.size != GCM_IV_LEN) {
                throw VaultEncryptionException("Invalid GCM IV length")
            }
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            GCM_PREFIX + codec.encode(combined)
        } catch (e: VaultEncryptionException) {
            throw e
        } catch (t: Throwable) {
            throw VaultEncryptionException("Authenticated encryption failed", t)
        }
    }

    fun decryptWithOrigin(
        cipherText: String,
        keyProvider: () -> SecretKey,
        codec: VaultBase64Codec,
    ): VaultDecryptResult {
        if (cipherText.isEmpty()) return VaultDecryptResult("", VaultDecryptOrigin.EMPTY)
        if (cipherText.startsWith(GCM_PREFIX)) {
            return try {
                val combined = codec.decode(cipherText.removePrefix(GCM_PREFIX))
                if (combined.size <= GCM_IV_LEN) {
                    return VaultDecryptResult("", VaultDecryptOrigin.FAILED)
                }
                val iv = combined.copyOfRange(0, GCM_IV_LEN)
                val data = combined.copyOfRange(GCM_IV_LEN, combined.size)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(GCM_TAG_BITS, iv))
                val plain = String(cipher.doFinal(data), Charsets.UTF_8)
                VaultDecryptResult(plain, VaultDecryptOrigin.AUTHENTICATED_GCM)
            } catch (_: Throwable) {
                // Fail closed: never decode corrupted/unverifiable gcm: payload as Base64
                VaultDecryptResult("", VaultDecryptOrigin.FAILED)
            }
        }
        return try {
            val legacyPlain = String(codec.decode(cipherText), Charsets.UTF_8)
            VaultDecryptResult(legacyPlain, VaultDecryptOrigin.LEGACY_BASE64)
        } catch (_: Throwable) {
            VaultDecryptResult("", VaultDecryptOrigin.FAILED)
        }
    }

    fun readAndMigrateSafely(
        raw: String?,
        keyProvider: () -> SecretKey,
        codec: VaultBase64Codec,
        atomicCommit: (String) -> Boolean,
    ): VaultDecryptResult {
        if (raw.isNullOrEmpty()) return VaultDecryptResult("", VaultDecryptOrigin.EMPTY)
        val result = decryptWithOrigin(raw, keyProvider, codec)
        if (result.origin == VaultDecryptOrigin.LEGACY_BASE64 && result.plainText.isNotEmpty()) {
            val migrated = runCatching { encryptStrict(result.plainText, keyProvider, codec) }.getOrNull()
            if (!migrated.isNullOrBlank() && migrated.startsWith(GCM_PREFIX)) {
                val committed = runCatching { atomicCommit(migrated) }.getOrDefault(false)
                if (committed) {
                    return VaultDecryptResult(result.plainText, VaultDecryptOrigin.AUTHENTICATED_GCM)
                }
            }
            // If encryption or atomic commit failed, legacy record stays untouched (no data loss)
        }
        return result
    }
}

class CryptoVault(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val androidBase64 = object : VaultBase64Codec {
        override fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
        override fun decode(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)
    }

    private val rawAccountStore = object : VaultRawStore {
        override fun read(): String? = prefs.getString(KEY_ACCOUNTS, null)
        override fun writeAtomic(value: String): Boolean = prefs.edit().putString(KEY_ACCOUNTS, value).commit()
    }

    private val accountCoordinator = VaultAccountStoreCoordinator(
        store = rawAccountStore,
        keyProvider = ::getOrCreateSecretKey,
        codec = androidBase64,
        lock = PROCESS_VAULT_LOCK,
        isValidPayload = { json -> parseAccountsJsonOrNull(json) != null },
        inconsistentFlag = PROCESS_STORE_INCONSISTENT,
    )

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun encrypt(plainText: String): String =
        VaultCryptoEngine.encryptStrict(plainText, ::getOrCreateSecretKey, androidBase64)

    fun decrypt(cipherText: String): String =
        VaultCryptoEngine.decryptWithOrigin(cipherText, ::getOrCreateSecretKey, androidBase64).plainText

    private fun parseAccountsJsonOrNull(decoded: String): List<SavedAccount>? = runCatching {
        val arr = JSONArray(decoded)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    SavedAccount(
                        username = o.optString("username"),
                        password = o.optString("password"),
                        deviceUuid = o.optString("deviceUuid"),
                        token = o.optString("token"),
                        fullName = o.optString("fullName"),
                        email = o.optString("email"),
                        phone = o.optString("phone"),
                        classCode = o.optString("classCode"),
                        faculty = o.optString("faculty"),
                        major = o.optString("major"),
                        cohort = o.optString("cohort"),
                        isDemo = o.optBoolean("isDemo", false),
                    ),
                )
            }
        }
    }.getOrNull()

    private fun serializeAccountsJson(accounts: List<SavedAccount>): String {
        val arr = JSONArray()
        accounts.forEach { a ->
            arr.put(
                JSONObject()
                    .put("username", a.username)
                    .put("password", a.password)
                    .put("deviceUuid", a.deviceUuid)
                    .put("token", a.token)
                    .put("fullName", a.fullName)
                    .put("email", a.email)
                    .put("phone", a.phone)
                    .put("classCode", a.classCode)
                    .put("faculty", a.faculty)
                    .put("major", a.major)
                    .put("cohort", a.cohort)
                    .put("isDemo", a.isDemo),
            )
        }
        return arr.toString()
    }

    fun getAccounts(): List<SavedAccount> = synchronized(PROCESS_VAULT_LOCK) {
        when (val res = accountCoordinator.load()) {
            is VaultStoreLoadResult.Absent -> emptyList()
            is VaultStoreLoadResult.Loaded -> parseAccountsJsonOrNull(res.payload).orEmpty()
            is VaultStoreLoadResult.Unreadable -> emptyList()
        }
    }

    fun saveAccount(account: SavedAccount, setActive: Boolean = true) = synchronized(PROCESS_VAULT_LOCK) {
        accountCoordinator.mutate { currentPayload ->
            val current = if (currentPayload == null) emptyList() else parseAccountsJsonOrNull(currentPayload).orEmpty()
            val next = current.filterNot { it.username == account.username }.toMutableList()
            next.add(0, account)
            serializeAccountsJson(next)
        }
        // Any successful account record replacement invalidates previously issued cache-write tickets.
        PROCESS_CACHE_TICKETS.revoke(account.username)
        if (setActive) {
            setActiveUsername(account.username)
        }
    }

    fun removeAccount(username: String) = synchronized(PROCESS_VAULT_LOCK) {
        var remainingFirst: String? = null
        accountCoordinator.mutate { currentPayload ->
            val current = if (currentPayload == null) emptyList() else parseAccountsJsonOrNull(currentPayload).orEmpty()
            val next = current.filterNot { it.username == username }
            remainingFirst = next.firstOrNull()?.username
            serializeAccountsJson(next)
        }
        PROCESS_CACHE_TICKETS.revoke(username)
        prefs.edit()
            .remove("cache_data_tkb_$username")
            .remove("cache_ts_tkb_$username")
            .remove("cache_data_exams_$username")
            .remove("cache_ts_exams_$username")
            .remove("cache_data_grades_$username")
            .remove("cache_ts_grades_$username")
            .apply()
        if (getActiveUsername() == username) {
            setActiveUsername(remainingFirst)
        }
    }

    fun updateToken(username: String, newToken: String) = synchronized(PROCESS_VAULT_LOCK) {
        accountCoordinator.mutate { currentPayload ->
            val current = if (currentPayload == null) emptyList() else parseAccountsJsonOrNull(currentPayload).orEmpty()
            val next = current.map {
                if (it.username == username) it.copy(token = newToken) else it
            }
            serializeAccountsJson(next)
        }
    }

    fun getActiveUsername(): String? = prefs.getString(KEY_ACTIVE_USER, null)

    fun setActiveUsername(username: String?) {
        prefs.edit().putString(KEY_ACTIVE_USER, username).apply()
    }

    fun getActiveAccount(): SavedAccount? {
        val accounts = getAccounts()
        val active = getActiveUsername()
        return accounts.firstOrNull { it.username == active } ?: accounts.firstOrNull()
    }

    fun getPreferredCampus(): String =
        prefs.getString(KEY_CAMPUS, HutechCampuses.ALL.first().name) ?: HutechCampuses.ALL.first().name

    fun setPreferredCampus(campusName: String) {
        prefs.edit().putString(KEY_CAMPUS, campusName).apply()
    }

    fun isDarkTheme(): Boolean = prefs.getBoolean(KEY_DARK_THEME, false)

    fun setDarkTheme(dark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, dark).apply()
    }

    fun getReminderSettings(): ReminderSettings = ReminderSettings(
        enabled = prefs.getBoolean(KEY_REM_ENABLED, true),
        minutesBefore = prefs.getInt(KEY_REM_MINUTES, 30),
        dailyBriefEnabled = prefs.getBoolean(KEY_REM_BRIEF, true),
        dailyBriefHour = prefs.getInt(KEY_REM_BRIEF_HOUR, 6),
        dailyBriefMinute = prefs.getInt(KEY_REM_BRIEF_MIN, 0),
        examReminderEnabled = prefs.getBoolean(KEY_REM_EXAM, true),
        urgentAcademicNews = prefs.getBoolean(KEY_REM_NEWS_URGENT, true),
        facultyNews = prefs.getBoolean(KEY_REM_NEWS_FACULTY, false),
        ctsvScholarshipNews = prefs.getBoolean(KEY_REM_NEWS_CTSV, false),
        activitiesSv5tNews = prefs.getBoolean(KEY_REM_NEWS_ACT, false),
        graduationNews = prefs.getBoolean(KEY_REM_NEWS_GRAD, false),
    )

    fun saveReminderSettings(settings: ReminderSettings) {
        prefs.edit()
            .putBoolean(KEY_REM_ENABLED, settings.enabled)
            .putInt(KEY_REM_MINUTES, settings.minutesBefore)
            .putBoolean(KEY_REM_BRIEF, settings.dailyBriefEnabled)
            .putInt(KEY_REM_BRIEF_HOUR, settings.dailyBriefHour)
            .putInt(KEY_REM_BRIEF_MIN, settings.dailyBriefMinute)
            .putBoolean(KEY_REM_EXAM, settings.examReminderEnabled)
            .putBoolean(KEY_REM_NEWS_URGENT, settings.urgentAcademicNews)
            .putBoolean(KEY_REM_NEWS_FACULTY, settings.facultyNews)
            .putBoolean(KEY_REM_NEWS_CTSV, settings.ctsvScholarshipNews)
            .putBoolean(KEY_REM_NEWS_ACT, settings.activitiesSv5tNews)
            .putBoolean(KEY_REM_NEWS_GRAD, settings.graduationNews)
            .apply()
    }

    // Typed permanent-note API; callers must retain revision from their displayed snapshot.
    private val noteCoordinator=StudyNoteStoreCoordinator(
        object:NoteRawStore {
            override fun read():String?=if(!prefs.contains(KEY_STUDY_NOTES))null else
                prefs.getString(KEY_STUDY_NOTES,null)?:throw IllegalStateException("Unreadable study note preference")
            override fun commit(raw:String):Boolean=prefs.edit().putString(KEY_STUDY_NOTES,raw).commit()
        },
        StudyNoteJsonCodec,
        PROCESS_NOTE_STATE,
    )
    internal fun loadStudyNoteSnapshot():NoteLoad=noteCoordinator.load()
    internal fun upsertStudyNote(expected:NoteRevision,subject:String,content:String,newId:String,updatedAtMs:Long):NoteMutation=
        noteCoordinator.upsert(expected,subject,content,newId,updatedAtMs)
    internal fun removeStudyNote(expected:NoteRevision,id:String):NoteMutation=noteCoordinator.remove(expected,id)

    fun recordAndGetDuplicateLecturerNames(entries: Collection<Pair<String, String>>): Set<String> = synchronized(PROCESS_VAULT_LOCK) {
        val map = mutableMapOf<String, MutableSet<String>>()
        val raw = prefs.getString(KEY_LECTURER_REGISTRY, null)
        if (!raw.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    val arr = obj.optJSONArray(name) ?: continue
                    val set = map.getOrPut(name) { mutableSetOf() }
                    for (i in 0 until arr.length()) {
                        val c = arr.optString(i)
                        if (c.isNotBlank()) set.add(c)
                    }
                }
            }
        }
        var changed = false
        for ((normName, code) in entries) {
            if (normName.isBlank() || code.isBlank()) continue
            if (map.getOrPut(normName) { mutableSetOf() }.add(code.uppercase())) {
                changed = true
            }
        }
        if (changed) {
            val out = JSONObject()
            map.forEach { (k, codes) ->
                val a = JSONArray()
                codes.forEach { a.put(it) }
                out.put(k, a)
            }
            prefs.edit().putString(KEY_LECTURER_REGISTRY, out.toString()).apply()
        }
        map.filterValues { it.size > 1 }.keys.toSet()
    }

    fun getSeenNoticeUrls(): Set<String> {
        val fifoRaw = prefs.getString(KEY_SEEN_NOTICES_FIFO, null)
        if (!fifoRaw.isNullOrBlank()) {
            return runCatching {
                val arr = JSONArray(fifoRaw)
                buildSet {
                    for (i in 0 until arr.length()) {
                        val u = arr.optString(i)
                        if (u.isNotBlank()) add(u)
                    }
                }
            }.getOrDefault(emptySet())
        }
        return prefs.getStringSet(KEY_SEEN_NOTICES, emptySet())?.toSet() ?: emptySet()
    }

    fun markNoticeUrlsSeen(urls: Collection<String>) = synchronized(PROCESS_VAULT_LOCK) {
        val existing = mutableListOf<String>()
        val fifoRaw = prefs.getString(KEY_SEEN_NOTICES_FIFO, null)
        if (!fifoRaw.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(fifoRaw)
                for (i in 0 until arr.length()) {
                    val u = arr.optString(i)
                    if (u.isNotBlank()) existing.add(u)
                }
            }
        } else {
            existing.addAll(prefs.getStringSet(KEY_SEEN_NOTICES, emptySet()).orEmpty())
        }
        val merged = (existing + urls).distinct().takeLast(200)
        val out = JSONArray()
        merged.forEach { out.put(it) }
        prefs.edit().putString(KEY_SEEN_NOTICES_FIFO, out.toString()).apply()
    }

    fun getSv5tEvidences(): List<Sv5tEvidence> {
        val raw = prefs.getString(KEY_SV5T_EVIDENCE, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val title = o.optString("title").trim()
                    if (title.isBlank()) continue
                    add(
                        Sv5tEvidence(
                            id = o.optString("id").ifBlank { "legacy_${i}_${title.hashCode()}" },
                            criterion = o.optString("criterion", "Học tập tốt"),
                            title = title,
                            eventDate = o.optString("eventDate", ""),
                            photoPath = o.optString("photoPath", ""),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addSv5tEvidence(evidence: Sv5tEvidence) = synchronized(PROCESS_VAULT_LOCK) {
        val list = getSv5tEvidences().toMutableList()
        list.add(0, evidence)
        persistSv5tEvidences(list)
    }

    fun removeSv5tEvidence(id: String) = synchronized(PROCESS_VAULT_LOCK) {
        val list = getSv5tEvidences()
        val removed = list.firstOrNull { it.id == id }
        if (removed != null && removed.photoPath.isNotBlank()) {
            runCatching { File(removed.photoPath).delete() }
        }
        persistSv5tEvidences(list.filterNot { it.id == id })
    }

    private fun persistSv5tEvidences(list: List<Sv5tEvidence>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("criterion", e.criterion)
                    .put("title", e.title)
                    .put("eventDate", e.eventDate)
                    .put("photoPath", e.photoPath)
                    .put("createdAtMs", e.createdAtMs),
            )
        }
        prefs.edit().putString(KEY_SV5T_EVIDENCE, arr.toString()).apply()
    }

    private fun cacheCoordinator(key: String): VaultCacheCoordinator {
        val dataKey = "cache_data_$key"
        val timeKey = "cache_ts_$key"
        val store = object : VaultCacheRawStore {
            override fun read(): VaultCacheRaw = VaultCacheRaw(
                prefs.getString(dataKey, null),
                if (prefs.contains(timeKey)) prefs.getLong(timeKey, 0L) else null,
            )
            override fun writeAtomic(record: VaultCacheRaw): Boolean {
                val editor = prefs.edit()
                if (record.raw == null) editor.remove(dataKey) else editor.putString(dataKey, record.raw)
                if (record.timestamp == null) editor.remove(timeKey) else editor.putLong(timeKey, record.timestamp)
                return editor.commit()
            }
        }
        return VaultCacheCoordinator(store, key, ::getOrCreateSecretKey, androidBase64,
            PROCESS_VAULT_LOCK, PROCESS_CACHE_INCONSISTENT, ::isCacheJson)
    }

    private fun isCacheJson(payload: String): Boolean = runCatching {
        val parser = org.json.JSONTokener(payload)
        val value = parser.nextValue()
        (value is JSONObject || value is JSONArray) && parser.nextClean() == '\u0000'
    }.getOrDefault(false)

    private fun isRegisteredForCache(username: String, deviceUuid: String): Boolean =
        runCatching { getAccounts().any { it.username == username && it.deviceUuid == deviceUuid } }
            .getOrDefault(false)

    internal fun beginCacheWrite(account: SavedAccount): VaultCacheTicket? = synchronized(PROCESS_VAULT_LOCK) {
        PROCESS_CACHE_TICKETS.begin(account.username, account.deviceUuid,
            isRegisteredForCache(account.username, account.deviceUuid))
    }

    // A cache write failure is nonfatal to the current fetched response; no plaintext fallback.
    internal fun saveCachedJson(key: String, payload: String, ticket: VaultCacheTicket?) = synchronized(PROCESS_VAULT_LOCK) {
        if (ticket != null && PROCESS_CACHE_TICKETS.allows(ticket, key,
                isRegisteredForCache(ticket.username, ticket.deviceUuid))) {
            cacheCoordinator(key).save(payload, System.currentTimeMillis())
        }
    }

    internal fun getCachedJsonState(key: String, maxAgeMs: Long): VaultCacheLoad {
        val result = cacheCoordinator(key).load()
        if (result !is VaultCacheLoad.Loaded) return result
        val now = System.currentTimeMillis()
        if (maxAgeMs < 0 || now < result.timestamp || now - result.timestamp > maxAgeMs)
            return VaultCacheLoad.Unreadable
        return result
    }

    fun getCachedJson(key: String, maxAgeMs: Long): String? =
        (getCachedJsonState(key, maxAgeMs) as? VaultCacheLoad.Loaded)?.payload

    companion object {
        private val PROCESS_VAULT_LOCK = Any()
        private val PROCESS_NOTE_STATE=NoteProcessState()
        private val PROCESS_STORE_INCONSISTENT = java.util.concurrent.atomic.AtomicBoolean(false)
        private val PROCESS_CACHE_INCONSISTENT = java.util.concurrent.atomic.AtomicBoolean(false)
        private val PROCESS_CACHE_TICKETS = VaultCacheTickets()
        private const val PREFS_NAME = "ehutech_pro_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "ehutech_pro_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LEN = 12

        private const val KEY_ACCOUNTS = "accounts_enc"
        private const val KEY_ACTIVE_USER = "active_username"
        private const val KEY_CAMPUS = "preferred_campus"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_REM_ENABLED = "rem_enabled"
        private const val KEY_REM_MINUTES = "rem_minutes"
        private const val KEY_REM_BRIEF = "rem_brief"
        private const val KEY_REM_BRIEF_HOUR = "rem_brief_hour"
        private const val KEY_REM_BRIEF_MIN = "rem_brief_min"
        private const val KEY_REM_EXAM = "rem_exam"
        private const val KEY_REM_NEWS_URGENT = "rem_news_urgent"
        private const val KEY_REM_NEWS_FACULTY = "rem_news_faculty"
        private const val KEY_REM_NEWS_CTSV = "rem_news_ctsv"
        private const val KEY_REM_NEWS_ACT = "rem_news_act"
        private const val KEY_REM_NEWS_GRAD = "rem_news_grad"
        private const val KEY_SEEN_NOTICES = "seen_notice_urls"
        private const val KEY_SEEN_NOTICES_FIFO = "seen_notice_urls_fifo"
        private const val KEY_LECTURER_REGISTRY = "lecturer_name_codes_v1"
        private const val KEY_SV5T_EVIDENCE = "sv5t_evidences"
        private const val KEY_STUDY_NOTES = "study_notes_v1"
    }
}
