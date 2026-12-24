package vn.ehutech.pro.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class CryptoVaultTest {

    private val jvmBase64 = object : VaultBase64Codec {
        override fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
        override fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)
    }

    private fun newAes256Key(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun isSimpleJsonArray(s: String): Boolean {
        val t = s.trim()
        return t.startsWith("[") && t.endsWith("]")
    }

    @Test
    fun encryptStrict_and_decrypt_roundTripAuthenticatedGcm() {
        val key = newAes256Key()
        val syntheticPayload = """[{"username":"2400000000","token":"synthetic-demo-token"}]"""

        val cipherText = VaultCryptoEngine.encryptStrict(syntheticPayload, { key }, jvmBase64)
        assertTrue(cipherText.startsWith(VaultCryptoEngine.GCM_PREFIX))
        assertFalse(cipherText.contains("2400000000"))
        assertFalse(cipherText.contains("synthetic-demo-token"))

        val decrypted = VaultCryptoEngine.decryptWithOrigin(cipherText, { key }, jvmBase64)
        assertEquals(VaultDecryptOrigin.AUTHENTICATED_GCM, decrypted.origin)
        assertEquals(syntheticPayload, decrypted.plainText)
    }

    @Test
    fun encryptStrict_failsClosed_neverFallsBackToBase64_andDoesNotLeakPlaintext() {
        val syntheticSecret = "synthetic-secret-value-never-log"
        val failingKeyProvider: () -> SecretKey = {
            throw RuntimeException("Simulated Keystore unavailable")
        }
        try {
            VaultCryptoEngine.encryptStrict(syntheticSecret, failingKeyProvider, jvmBase64)
            fail("Expected VaultEncryptionException when Keystore fails")
        } catch (ex: VaultEncryptionException) {
            assertFalse(ex.message.orEmpty().contains(syntheticSecret))
        }
    }

    @Test
    fun transientKeyFailure_returnsUnreadable_blocksOverwrite_andRecoversIntact() {
        val key = newAes256Key()
        val originalPayload = """[{"username":"2400000000","fullName":"Original User"}]"""
        val validGcmBlob = VaultCryptoEngine.encryptStrict(originalPayload, { key }, jvmBase64)

        var rawBlob: String? = validGcmBlob
        var keyAvailable = false
        val store = object : VaultRawStore {
            override fun read(): String? = rawBlob
            override fun writeAtomic(value: String): Boolean {
                rawBlob = value
                return true
            }
        }
        val coordinator = VaultAccountStoreCoordinator(
            store = store,
            keyProvider = { if (keyAvailable) key else throw IllegalStateException("Transient Keystore error") },
            codec = jvmBase64,
            lock = Any(),
            isValidPayload = ::isSimpleJsonArray,
        )

        // 1. During transient failure: load is UNREADABLE (NOT Absent/empty)
        val failedLoad = coordinator.load()
        assertTrue(failedLoad is VaultStoreLoadResult.Unreadable)

        // 2. Mutation MUST refuse to overwrite valid encrypted blob with empty-derived list
        try {
            coordinator.mutate { """[{"username":"9999999999"}]""" }
            fail("Expected VaultEncryptionException when store is unreadable")
        } catch (_: VaultEncryptionException) {
            // expected
        }
        assertEquals(validGcmBlob, rawBlob)

        // 3. Keystore recovers: exact original blob is still intact and decrypts cleanly
        keyAvailable = true
        val recovered = coordinator.load()
        assertTrue(recovered is VaultStoreLoadResult.Loaded)
        assertEquals(originalPayload, (recovered as VaultStoreLoadResult.Loaded).payload)
    }

    @Test
    fun malformedJsonInsideValidGcm_returnsUnreadable_andPreservesExactOldBlob() {
        val key = newAes256Key()
        val malformedPayload = "{not-a-json-array"
        val malformedGcmBlob = VaultCryptoEngine.encryptStrict(malformedPayload, { key }, jvmBase64)
        var rawBlob: String? = malformedGcmBlob
        val store = object : VaultRawStore {
            override fun read(): String? = rawBlob
            override fun writeAtomic(value: String): Boolean {
                rawBlob = value
                return true
            }
        }
        val coordinator = VaultAccountStoreCoordinator(
            store = store,
            keyProvider = { key },
            codec = jvmBase64,
            lock = Any(),
            isValidPayload = ::isSimpleJsonArray,
        )

        assertTrue(coordinator.load() is VaultStoreLoadResult.Unreadable)
        try {
            coordinator.mutate { """[{"username":"2400000000"}]""" }
            fail("Expected refusal to overwrite malformed store")
        } catch (_: VaultEncryptionException) {
            // expected
        }
        assertEquals(malformedGcmBlob, rawBlob)
    }

    @Test
    fun commitFailure_marksStoreInconsistent_blocksWritesAcrossInstances_andRecoversAfterRestart() {
        val key = newAes256Key()
        val initialPayload = """[{"username":"2400000000","fullName":"Initial"}]"""
        val diskInitialBlob = VaultCryptoEngine.encryptStrict(initialPayload, { key }, jvmBase64)

        // Simulate Android SharedPreferences behavior: commit()=false still mutated in-memory map!
        var inMemoryBlob: String? = diskInitialBlob
        var diskBlob: String? = diskInitialBlob
        var allowCommit = false
        val sharedLock = Any()
        val sharedInconsistent = AtomicBoolean(false)

        val flakyStore = object : VaultRawStore {
            override fun read(): String? = inMemoryBlob
            override fun writeAtomic(value: String): Boolean {
                inMemoryBlob = value // in-memory updated even when disk flush fails!
                if (!allowCommit) return false
                diskBlob = value
                return true
            }
        }

        val instanceA = VaultAccountStoreCoordinator(flakyStore, { key }, jvmBase64, sharedLock, ::isSimpleJsonArray, sharedInconsistent)
        val instanceB = VaultAccountStoreCoordinator(flakyStore, { key }, jvmBase64, sharedLock, ::isSimpleJsonArray, sharedInconsistent)

        // Commit fails AND rollback commit also fails -> process-wide inconsistent flag set
        try {
            instanceA.mutate { """[{"username":"2400000001"}]""" }
            fail("Expected VaultEncryptionException on commit=false")
        } catch (_: VaultEncryptionException) {
            // expected
        }
        assertTrue(instanceA.isInconsistent())
        assertTrue(instanceB.isInconsistent())
        assertTrue(instanceB.load() is VaultStoreLoadResult.Unreadable)
        // Disk still has original intact blob; subsequent writes blocked even if allowCommit flips true
        allowCommit = true
        try {
            instanceB.mutate { """[{"username":"2400000002"}]""" }
            fail("Expected writes to remain blocked while store is inconsistent")
        } catch (_: VaultEncryptionException) {
            // expected
        }
        assertEquals(diskInitialBlob, diskBlob)

        // Simulated process restart: fresh process flag + store reloaded from disk -> retry succeeds!
        val restartedStore = object : VaultRawStore {
            override fun read(): String? = diskBlob
            override fun writeAtomic(value: String): Boolean {
                diskBlob = value
                return true
            }
        }
        val restarted = VaultAccountStoreCoordinator(restartedStore, { key }, jvmBase64, Any(), ::isSimpleJsonArray, AtomicBoolean(false))
        val afterRestart = restarted.load() as VaultStoreLoadResult.Loaded
        assertEquals(initialPayload, afterRestart.payload)

        val updatedPayload = """[{"username":"2400000002","fullName":"Retry OK"}]"""
        restarted.mutate { updatedPayload }
        assertEquals(updatedPayload, (restarted.load() as VaultStoreLoadResult.Loaded).payload)
    }

    @Test
    fun legacyBase64_migratesAtomically_andNeverOverwritesNewerGcmSave() {
        val key = newAes256Key()
        val legacyPayload = """[{"username":"2400000000","fullName":"Demo Legacy"}]"""
        var rawBlob: String? = jvmBase64.encode(legacyPayload.toByteArray(Charsets.UTF_8))
        var writes = 0

        val store = object : VaultRawStore {
            override fun read(): String? = rawBlob
            override fun writeAtomic(value: String): Boolean {
                writes++
                rawBlob = value
                return true
            }
        }
        val sharedLock = Any()
        val inst1 = VaultAccountStoreCoordinator(store, { key }, jvmBase64, sharedLock, ::isSimpleJsonArray)
        val inst2 = VaultAccountStoreCoordinator(store, { key }, jvmBase64, sharedLock, ::isSimpleJsonArray)

        val loaded = inst1.load() as VaultStoreLoadResult.Loaded
        assertEquals(VaultDecryptOrigin.AUTHENTICATED_GCM, loaded.origin)
        assertEquals(legacyPayload, loaded.payload)
        assertEquals(1, writes)
        assertTrue(rawBlob!!.startsWith(VaultCryptoEngine.GCM_PREFIX))

        // Second instance immediately sees migrated GCM without stale per-instance cache
        val secondLoad = inst2.load() as VaultStoreLoadResult.Loaded
        assertEquals(VaultDecryptOrigin.AUTHENTICATED_GCM, secondLoad.origin)
        assertEquals(legacyPayload, secondLoad.payload)
        assertEquals(1, writes)
    }

    @Test
    fun corruptedGcm_failsClosed_neverFallsBackToBase64() {
        val key = newAes256Key()
        val otherKey = newAes256Key()
        val syntheticPayload = """[{"username":"2400000000"}]"""
        val encrypted = VaultCryptoEngine.encryptStrict(syntheticPayload, { key }, jvmBase64)

        val wrongKeyRes = VaultCryptoEngine.decryptWithOrigin(encrypted, { otherKey }, jvmBase64)
        assertEquals(VaultDecryptOrigin.FAILED, wrongKeyRes.origin)
        assertEquals("", wrongKeyRes.plainText)

        val truncatedRes = VaultCryptoEngine.decryptWithOrigin("gcm:AAAA", { key }, jvmBase64)
        assertEquals(VaultDecryptOrigin.FAILED, truncatedRes.origin)
        assertEquals("", truncatedRes.plainText)
    }

    @Test
    fun mutateTriggeredLegacyMigration_commitAndRollbackFail_poisonsAndBlocksThirdWrite() {
        val key = newAes256Key()
        val legacyPayload = """[{"username":"2400000000","fullName":"Legacy Poison Test"}]"""
        val initialLegacyRaw = jvmBase64.encode(legacyPayload.toByteArray(Charsets.UTF_8))
        var inMemoryBlob: String? = initialLegacyRaw
        var diskBlob: String? = initialLegacyRaw
        var writeAttempts = 0
        val sharedLock = Any()
        val sharedPoison = AtomicBoolean(false)

        val failingStore = object : VaultRawStore {
            override fun read(): String? = inMemoryBlob
            override fun writeAtomic(value: String): Boolean {
                writeAttempts++
                inMemoryBlob = value
                return false // both migration commit and rollback commit fail
            }
        }

        val instA = VaultAccountStoreCoordinator(failingStore, { key }, jvmBase64, sharedLock, ::isSimpleJsonArray, sharedPoison)
        val instB = VaultAccountStoreCoordinator(failingStore, { key }, jvmBase64, sharedLock, ::isSimpleJsonArray, sharedPoison)

        try {
            instA.mutate { """[{"username":"9999999999","fullName":"Must Not Third Write"}]""" }
            fail("Expected VaultEncryptionException after migration commit+rollback failure")
        } catch (_: VaultEncryptionException) {
            // expected
        }

        // Exactly 2 writes attempted (1 failed migration + 1 failed rollback); NO third mutate write!
        assertEquals(2, writeAttempts)
        assertTrue(instA.isInconsistent())
        assertTrue(instB.isInconsistent())
        assertTrue(instB.load() is VaultStoreLoadResult.Unreadable)
        assertEquals(initialLegacyRaw, diskBlob)
    }
}
