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
 * Lưu trữ cục bộ mã hóa tại chỗ bằng Android Keystore (AES-256-GCM).
 * Bảo vệ mật khẩu & JWT tương đương Fernet AES trong e-HUTECH v2.
 */
class CryptoVault(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val vaultLock = Any()
    @Volatile private var cachedAccounts: List<SavedAccount>? = null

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

    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            "gcm:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse {
            Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    fun decrypt(cipherText: String): String {
        if (cipherText.isEmpty()) return ""
        return runCatching {
            if (cipherText.startsWith("gcm:")) {
                val combined = Base64.decode(cipherText.removePrefix("gcm:"), Base64.NO_WRAP)
                val iv = combined.copyOfRange(0, GCM_IV_LEN)
                val data = combined.copyOfRange(GCM_IV_LEN, combined.size)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
                String(cipher.doFinal(data), Charsets.UTF_8)
            } else {
                String(Base64.decode(cipherText, Base64.NO_WRAP), Charsets.UTF_8)
            }
        }.getOrDefault("")
    }

    fun getAccounts(): List<SavedAccount> {
        cachedAccounts?.let { return it }
        synchronized(vaultLock) {
            cachedAccounts?.let { return it }
            val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList<SavedAccount>().also { cachedAccounts = it }
            val decoded = decrypt(raw)
            if (decoded.isBlank()) return emptyList<SavedAccount>().also { cachedAccounts = it }
            val parsed = runCatching {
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
            }.getOrDefault(emptyList())
            cachedAccounts = parsed
            return parsed
        }
    }

    fun saveAccount(account: SavedAccount, setActive: Boolean = true) = synchronized(vaultLock) {
        val list = getAccounts().filterNot { it.username == account.username }.toMutableList()
        list.add(0, account)
        persistAccounts(list)
        if (setActive) {
            setActiveUsername(account.username)
        }
    }

    fun removeAccount(username: String) = synchronized(vaultLock) {
        val list = getAccounts().filterNot { it.username == username }
        persistAccounts(list)
        prefs.edit()
            .remove("cache_data_tkb_$username")
            .remove("cache_ts_tkb_$username")
            .remove("cache_data_exams_$username")
            .remove("cache_ts_exams_$username")
            .remove("cache_data_grades_$username")
            .remove("cache_ts_grades_$username")
            .apply()
        if (getActiveUsername() == username) {
            setActiveUsername(list.firstOrNull()?.username)
        }
    }

    fun updateToken(username: String, newToken: String) = synchronized(vaultLock) {
        val list = getAccounts().map {
            if (it.username == username) it.copy(token = newToken) else it
        }
        persistAccounts(list)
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

    fun getStudyNotes(): List<vn.ehutech.pro.domain.StudyNote> {
        val raw = prefs.getString(KEY_STUDY_NOTES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        vn.ehutech.pro.domain.StudyNote(
                            id = o.optString("id"),
                            subject = o.optString("subject"),
                            content = o.optString("content"),
                            updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveStudyNotes(notes: List<vn.ehutech.pro.domain.StudyNote>) {
        val arr = JSONArray()
        notes.forEach { n ->
            arr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("subject", n.subject)
                    .put("content", n.content)
                    .put("updatedAtMs", n.updatedAtMs),
            )
        }
        prefs.edit().putString(KEY_STUDY_NOTES, arr.toString()).apply()
    }

    fun recordAndGetDuplicateLecturerNames(entries: Collection<Pair<String, String>>): Set<String> = synchronized(vaultLock) {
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

    fun markNoticeUrlsSeen(urls: Collection<String>) = synchronized(vaultLock) {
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

    fun addSv5tEvidence(evidence: Sv5tEvidence) = synchronized(vaultLock) {
        val list = getSv5tEvidences().toMutableList()
        list.add(0, evidence)
        persistSv5tEvidences(list)
    }

    fun removeSv5tEvidence(id: String) = synchronized(vaultLock) {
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

    fun saveCachedJson(key: String, payload: String) {
        prefs.edit()
            .putString("cache_data_$key", payload)
            .putLong("cache_ts_$key", System.currentTimeMillis())
            .apply()
    }

    fun getCachedJson(key: String, maxAgeMs: Long): String? {
        val ts = prefs.getLong("cache_ts_$key", 0L)
        if (ts == 0L || System.currentTimeMillis() - ts > maxAgeMs) return null
        return prefs.getString("cache_data_$key", null)
    }

    private fun persistAccounts(accounts: List<SavedAccount>) {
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
        cachedAccounts = accounts
        prefs.edit().putString(KEY_ACCOUNTS, encrypt(arr.toString())).apply()
    }

    companion object {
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
