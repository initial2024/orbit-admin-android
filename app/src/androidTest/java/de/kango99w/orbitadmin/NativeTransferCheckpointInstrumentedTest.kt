package de.kango99w.orbitadmin

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NativeTransferCheckpointInstrumentedTest {
 @Test fun encryptedCheckpointSurvivesStoreReopenAndRejectsWrongOwnerAndTampering(){
    val context=ApplicationProvider.getApplicationContext<Context>()
    val owner="checkpoint-test-device-a"
    val other="checkpoint-test-device-b"
    val first=NativeTransferCheckpointStore(context)
    val key=ByteArray(32){42}
    val id="x".repeat(32)
    val token="t".repeat(43)
    val plain="private-checkpoint-fixture".toByteArray()
    val packet=NativeLargeDropUploader.encrypt(plain,id,key,"chunk",0,1)
    val manifest=NativeLargeDropUploader.encrypt("fixture-manifest".toByteArray(),id,key,"manifest")
    assertTrue(first.clearAll())
    try{
       assertTrue(first.begin(owner))
       assertFalse(first.begin(owner))
       assertFalse(first.begin(other))
       assertNull(first.load(owner))
       val h=first.writePacket(owner,0,packet)
       val mh=first.writePacket(owner,13,manifest)
       val r=NativeTransferCheckpointStore.Record(id,token,key,System.currentTimeMillis()+600000,plain.size.toLong(),listOf(h),mh)
       first.seal(owner,r)
       val reopened=NativeTransferCheckpointStore(context)
       assertNull(reopened.load(other))
       val loaded=requireNotNull(reopened.load(owner))
       try{
          assertArrayEquals(key,loaded.key)
          assertEquals(token,loaded.token)
          assertArrayEquals(packet,reopened.readPacket(owner,loaded,0))
          assertArrayEquals(manifest,reopened.readPacket(owner,loaded,13))
          val root=File(context.noBackupFilesDir,"orbit-transfer-checkpoints-v1")
          val folder=root.listFiles()!!.single()
          val meta=File(folder,"checkpoint").readBytes()
          assertFalse(String(meta,Charsets.ISO_8859_1).contains(token))
          assertFalse(String(File(folder,"chunk-0").readBytes(),Charsets.ISO_8859_1).contains(String(plain)))
          reopened.seal(owner,loaded.copy(finalizing=true))
          val finalizing=requireNotNull(reopened.load(owner))
          assertTrue(finalizing.finalizing);finalizing.wipe()
          assertFalse(reopened.compactReadyUpload(owner,loaded))
          val file=File(folder,"chunk-0")
          val bad=file.readBytes();bad[0]=(bad[0].toInt() xor 1).toByte();file.writeBytes(bad)
          try{reopened.readPacket(owner,loaded,0);fail("tampered ciphertext accepted")}catch(_:java.io.IOException){}
          val confirmed=requireNotNull(reopened.load(owner))
          try{
              assertTrue(reopened.compactReadyUpload(owner,confirmed))
              assertFalse(File(folder,"chunk-0").exists())
              assertFalse(File(folder,"manifest").exists())
              val remaining=requireNotNull(reopened.load(owner))
              assertArrayEquals(key,remaining.key)
              assertTrue(remaining.finalizing);remaining.wipe()
          }finally{confirmed.wipe()}
       }finally{loaded.wipe()}
    }finally{first.clearAll();key.fill(0);plain.fill(0);packet.fill(0);manifest.fill(0)}
 }
}
