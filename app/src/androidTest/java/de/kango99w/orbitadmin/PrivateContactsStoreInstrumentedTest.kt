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
class PrivateContactsStoreInstrumentedTest {
 @Test fun encryptsAndIsolatesOwnersAndRejectsTampering(){
   val context=InstrumentationRegistry.getInstrumentation().targetContext
   val store=PrivateContactsStore(context)
   val owner="test_"+UUID.randomUUID().toString().replace("-","").take(20)
   val other="test_"+UUID.randomUUID().toString().replace("-","").take(20)
   val marker="contact-"+UUID.randomUUID()
   val rows=listOf(PrivateContact(marker,"sample@example.test"))
   val name=MessageDigest.getInstance("SHA-256").digest(("orbit-private-contacts-v1:"+owner).toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
   val file=File(context.noBackupFilesDir,"orbit-private-contacts/"+name+".contacts")
   try {
      val epoch=store.epoch()
      assertTrue(store.save(owner,epoch,rows));assertEquals(rows,store.load(owner,epoch))
      assertEquals(emptyList<PrivateContact>(),store.load(other,epoch))
      val changed=rows+PrivateContact("Second","second@example.test")
      assertTrue(store.save(owner,epoch,changed,rows))
      assertFalse(store.save(owner,epoch,emptyList(),rows))
      assertEquals(changed,store.load(owner,epoch))
      assertFalse(String(file.readBytes(),Charsets.ISO_8859_1).contains(marker))
      store.invalidate();assertFalse(store.save(owner,epoch,emptyList()))
      val raw=file.readBytes();raw[raw.lastIndex]=(raw.last().toInt() xor 1).toByte();file.writeBytes(raw)
      assertNull(store.load(owner,store.epoch()));assertFalse(store.save(owner,store.epoch(),emptyList()))
   }finally{file.delete()}
 }
}
