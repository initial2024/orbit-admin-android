package de.kango99w.orbitadmin

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AgendaStoreInstrumentedTest {
    @Test fun encryptedCrudRejectsStaleWritesCorruptionAndOwnerChangesWithoutTouchingReceipts() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = PrivateSentStore(context)
        val owner = "test_" + UUID.randomUUID().toString().replace("-", "").take(20)
        val other = "test_" + UUID.randomUUID().toString().replace("-", "").take(20)
        val epoch = store.epoch()
        val marker = "memo-" + UUID.randomUUID()
        val item = AgendaMemo(UUID.randomUUID().toString(), LocalDate.of(2028,2,29), marker)
        val revised = item.copy(text = "edited")
        val receipt = PrivateSentReceipt(UUID.randomUUID().toString(), NativePrivateMailClient.SENDERS.first(),
            "example@example.test", "test", 1800000000000L, "2028-01-01T00:00:00Z")
        fun file(kind: String): File {
            val name = MessageDigest.getInstance("SHA-256").digest(("orbit-private-" + kind + "-v1:" + owner).toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            return File(context.noBackupFilesDir, "orbit-private-sent/$name.$kind")
        }
        val agenda = file("agenda")
        val sent = file("sent")
        try {
            assertTrue(store.append(owner, epoch, receipt))
            val original = sent.readBytes()
            val device = requireNotNull(LocalAgendaScope.ordinary(UUID.randomUUID().toString())).owner
            assertNull(store.load(device, epoch))
            assertFalse(store.append(device, epoch, receipt))
            assertFalse(store.save(device, epoch, emptyList()))
            assertEquals(emptyList<AgendaMemo>(), store.memos(device, epoch))
            assertTrue(store.replaceMemos(owner, epoch, emptyList(), listOf(item)))
            assertFalse(String(agenda.readBytes(), Charsets.ISO_8859_1).contains(marker))
            assertEquals(listOf(item), PrivateSentStore(context).memos(owner, epoch))
            assertEquals(emptyList<AgendaMemo>(), store.memos(other, epoch))
            assertFalse(store.replaceMemos(owner, epoch, emptyList(), emptyList()))
            assertTrue(store.replaceMemos(owner, epoch, listOf(item), listOf(revised)))
            assertEquals(listOf(revised), store.memos(owner, epoch))
            assertTrue(store.replaceMemos(owner, epoch, listOf(revised), emptyList()))
            assertEquals(emptyList<AgendaMemo>(), store.memos(owner, epoch))
            store.invalidate()
            assertNull(store.memos(owner, epoch))
            assertFalse(store.replaceMemos(owner, epoch, emptyList(), listOf(item)))
            agenda.writeBytes(original)
            assertNull(store.memos(owner, store.epoch()))
            assertFalse(store.replaceMemos(owner, store.epoch(), emptyList(), listOf(item)))
            assertArrayEquals(original, sent.readBytes())
            assertEquals(listOf(receipt), store.load(owner, store.epoch()))
        } finally {
            agenda.delete()
            sent.delete()
        }
    }
}
