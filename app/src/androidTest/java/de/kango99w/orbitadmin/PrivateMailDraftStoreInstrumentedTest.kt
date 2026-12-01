package de.kango99w.orbitadmin

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PrivateMailDraftStoreInstrumentedTest {
    @Test fun encryptedDraftRoundTripRejectsCrossOwnerTamperingAndStaleEpoch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = PrivateMailDraftStore(context)
        val owner = "test_" + UUID.randomUUID().toString().replace("-","").take(24)
        val other = "test_" + UUID.randomUUID().toString().replace("-","").take(24)
        val marker = "draft-test-" + UUID.randomUUID()
        val draft = PrivateMailDraft(NativePrivateMailClient.SENDERS.first(),
            "fixture@example.test","","","Fixture",marker,"",UUID.randomUUID().toString())
        val name = MessageDigest.getInstance("SHA-256")
            .digest(("orbit-private-draft-v1:" + owner).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val file = File(context.noBackupFilesDir, "orbit-private-drafts/" + name + ".draft")
        try {
            val initial = store.epoch()
            assertTrue(store.save(owner,draft,initial))
            assertEquals(draft,store.load(owner))
            assertNull(store.load(other))
            assertFalse(String(file.readBytes(),Charsets.ISO_8859_1).contains(marker))
            store.invalidate()
            assertFalse(store.save(owner,draft,initial))
            assertFalse(store.delete(owner,initial))
            val bytes = file.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
            file.writeBytes(bytes)
            assertNull(store.load(owner))
            assertTrue(store.delete(owner,store.epoch()))
            assertNull(store.load(owner))
        } finally {
            store.delete(owner,store.epoch())
        }
    }
}
