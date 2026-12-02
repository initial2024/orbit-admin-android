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
class PrivateSentStoreInstrumentedTest {
 @Test fun encryptedOwnerIsolationDeduplicationAndCancellation(){
   val context=InstrumentationRegistry.getInstrumentation().targetContext
   val store=PrivateSentStore(context)
   val owner="test_"+UUID.randomUUID().toString().replace("-","").take(20)
   val other="test_"+UUID.randomUUID().toString().replace("-","").take(20)
   val marker="receipt-"+UUID.randomUUID()
   val row=PrivateSentReceipt(UUID.randomUUID().toString(),NativePrivateMailClient.SENDERS.first(),"example@example.test",marker,1800000000000L,"2028-01-01T00:00:00Z")
   val name=MessageDigest.getInstance("SHA-256").digest(("orbit-private-sent-v1:"+owner).toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
   val file=File(context.noBackupFilesDir,"orbit-private-sent/"+name+".sent")
   try{
      val epoch=store.epoch()
      assertTrue(store.append(owner,epoch,row));assertTrue(store.append(owner,epoch,row))
      assertEquals(listOf(row),store.load(owner,epoch));assertEquals(emptyList<PrivateSentReceipt>(),store.load(other,epoch))
      assertFalse(String(file.readBytes(),Charsets.ISO_8859_1).contains(marker))
      assertTrue(store.canceled(owner,epoch,row.id));assertTrue(store.load(owner,epoch)!!.single().canceled)
      store.invalidate();assertFalse(store.append(owner,epoch,row))
      val raw=file.readBytes();raw[raw.lastIndex]=(raw.last().toInt() xor 1).toByte();file.writeBytes(raw)
      assertNull(store.load(owner,store.epoch()));assertFalse(store.append(owner,store.epoch(),row))
   }finally{file.delete()}
 }
}
