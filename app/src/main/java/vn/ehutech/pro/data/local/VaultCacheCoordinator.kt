package vn.ehutech.pro.data.local

import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.SecretKey

internal data class VaultCacheRaw(val raw: String?, val timestamp: Long?)
internal interface VaultCacheRawStore {
    fun read(): VaultCacheRaw
    fun writeAtomic(record: VaultCacheRaw): Boolean
}
internal sealed class VaultCacheLoad {
    object Absent : VaultCacheLoad()
    object Unreadable : VaultCacheLoad()
    data class Loaded(val payload: String, val timestamp: Long, val legacy: Boolean) : VaultCacheLoad()
}

/** Offline coordinator; existing crypto engine remains the only cipher implementation. */
internal class VaultCacheCoordinator(
    private val store: VaultCacheRawStore,
    private val slot: String,
    private val keyProvider: () -> SecretKey,
    private val codec: VaultBase64Codec,
    private val lock: Any,
    private val inconsistent: AtomicBoolean,
    private val validJson: (String) -> Boolean,
) {
    private companion object { const val PREFIX = "cache:v1:" }

    private fun binding(timestamp: Long) = slot.length.toString() + ":" + slot + ":" + timestamp + ":"
    private fun decode(record: VaultCacheRaw): VaultCacheLoad {
        val raw = record.raw
        val timestamp = record.timestamp
        if (raw == null && timestamp == null) return VaultCacheLoad.Absent
        if (raw.isNullOrBlank() || timestamp == null || timestamp <= 0L) return VaultCacheLoad.Unreadable
        if (raw.startsWith(PREFIX)) {
            val ciphertext = raw.removePrefix(PREFIX)
            if (!ciphertext.startsWith(VaultCryptoEngine.GCM_PREFIX)) return VaultCacheLoad.Unreadable
            val result = VaultCryptoEngine.decryptWithOrigin(ciphertext, keyProvider, codec)
            val expected = binding(timestamp)
            if (result.origin != VaultDecryptOrigin.AUTHENTICATED_GCM || !result.plainText.startsWith(expected))
                return VaultCacheLoad.Unreadable
            val payload = result.plainText.removePrefix(expected)
            return if (validJson(payload)) VaultCacheLoad.Loaded(payload, timestamp, false)
                else VaultCacheLoad.Unreadable
        }
        // Historical records are plain JSON. Do not rewrite merely to read them.
        return if (validJson(raw)) VaultCacheLoad.Loaded(raw, timestamp, true)
            else VaultCacheLoad.Unreadable
    }

    fun load(): VaultCacheLoad = synchronized(lock) {
        if (inconsistent.get()) VaultCacheLoad.Unreadable
        else runCatching { decode(store.read()) }.getOrDefault(VaultCacheLoad.Unreadable)
    }

    fun save(payload: String, timestamp: Long): Boolean = synchronized(lock) {
        if (inconsistent.get() || timestamp <= 0L || !runCatching { validJson(payload) }.getOrDefault(false))
            return@synchronized false
        val previous = runCatching { store.read() }.getOrNull() ?: return@synchronized false
        if (runCatching { decode(previous) }.getOrDefault(VaultCacheLoad.Unreadable) is VaultCacheLoad.Unreadable)
            return@synchronized false
        val encrypted = runCatching {
            VaultCryptoEngine.encryptStrict(binding(timestamp) + payload, keyProvider, codec)
        }.getOrNull() ?: return@synchronized false
        if (!encrypted.startsWith(VaultCryptoEngine.GCM_PREFIX)) return@synchronized false
        val next = VaultCacheRaw(PREFIX + encrypted, timestamp)
        if (runCatching { store.writeAtomic(next) && store.read() == next }.getOrDefault(false))
            return@synchronized true
        // commit=false may update in-memory preferences: restore exact old value AND time.
        if (!runCatching { store.writeAtomic(previous) && store.read() == previous }.getOrDefault(false))
            inconsistent.set(true)
        false
    }
}

/** Opaque process-local ticket. Registry methods are called only under the vault lock. */
internal class VaultCacheTicket internal constructor(
    val username: String,
    val deviceUuid: String,
    internal val generation: Any,
)
internal class VaultCacheTickets {
    private val generations = mutableMapOf<String, Any>()
    fun begin(username: String, deviceUuid: String, registered: Boolean): VaultCacheTicket? {
        if (!registered || username.isBlank() || deviceUuid.isBlank()) return null
        return VaultCacheTicket(username, deviceUuid, generations.getOrPut(username) { Any() })
    }
    fun revoke(username: String) { generations.remove(username) }
    fun allows(ticket: VaultCacheTicket, key: String, registered: Boolean): Boolean =
        registered && generations[ticket.username] === ticket.generation &&
            key in setOf("tkb_${ticket.username}", "exams_${ticket.username}", "grades_${ticket.username}")
}
