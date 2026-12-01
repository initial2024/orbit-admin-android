package de.kango99w.orbitadmin
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray
import java.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.GCMParameterSpec

class NativeLargeDropReceiverTest {
 @Test fun onlyExactOfficialShareLinksAreAccepted(){
   val key=Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32){1})
   val link="https://inbox.kango99w.de/?large-drop="+"x".repeat(32)+"#v=2&k="+key
   assertNotNull(NativeLargeDropReceiver.parse(link))
   assertNull(NativeLargeDropReceiver.parse(link.replace("inbox.kango99w.de","other.example")))
   assertNull(NativeLargeDropReceiver.parse(link.replace("#v=2","&resume=1#v=2")))
   assertNull(NativeLargeDropReceiver.parse(link.substringBefore("#")))
 }
 @Test fun webProtocolAadBindsChunkAndDropIdentity(){
   val id="x".repeat(32);val key=ByteArray(32){2};val iv=ByteArray(12){3}
   val cipher=Cipher.getInstance("AES/GCM/NoPadding")
   cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv))
   cipher.updateAAD("kango-large-temp-drop:v2:$id:chunk:0:1".toByteArray())
   val packet=iv+cipher.doFinal(byteArrayOf(1,2,3))
   val link=NativeLargeDropReceiver.Link(id,key)
   assertArrayEquals(byteArrayOf(1,2,3),NativeLargeDropReceiver.decrypt(packet,link,"chunk",0,1))
   assertThrows(Exception::class.java){NativeLargeDropReceiver.decrypt(packet,link,"chunk",1,1)}
   assertThrows(Exception::class.java){NativeLargeDropReceiver.decrypt(packet,link.copy(id="y".repeat(32)),"chunk",0,1)}
 }
 @Test fun multiFileManifestAndZipPreserveBoundariesAndDuplicateNames(){
   val files=JSONArray().put(JSONObject().put("name","same.txt").put("size",2))
     .put(JSONObject().put("name","same.txt").put("size",3))
   val v=JSONObject().put("v",3).put("files",files).put("size",5)
     .put("chunk_size",NativeLargeDropReceiver.CHUNK).put("chunk_count",1)
     .put("chunk_plain_sha256",JSONArray().put("x".repeat(43)))
   val m=NativeLargeDropReceiver.manifest(v)
   assertEquals("Orbit-files.zip",m.name)
   assertEquals(2,m.entries.size)
   val out=ByteArrayOutputStream()
   NativeLargeDropReceiver.writeVerifiedPayload(m,out,{true}){byteArrayOf(1,2,3,4,5)}
   ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip->
      assertEquals("01-same.txt",zip.nextEntry.name)
      assertArrayEquals(byteArrayOf(1,2),zip.readBytes())
      assertEquals("02-same.txt",zip.nextEntry.name)
      assertArrayEquals(byteArrayOf(3,4,5),zip.readBytes())
      assertNull(zip.nextEntry)
   }
   assertThrows(Exception::class.java){NativeLargeDropReceiver.manifest(JSONObject(v.toString()).put("size",6))}
   val bad=JSONObject(v.toString())
   bad.getJSONArray("files").getJSONObject(0).put("name","../escape")
   assertThrows(Exception::class.java){NativeLargeDropReceiver.manifest(bad)}
   assertThrows(Exception::class.java){NativeLargeDropReceiver.writeVerifiedPayload(m,ByteArrayOutputStream(),{false}){byteArrayOf(1,2,3,4,5)}}
 }
 @Test fun legacySingleFileRemainsRawNotZip(){
   val v=JSONObject().put("v",2).put("name","test.bin").put("size",3)
     .put("chunk_size",NativeLargeDropReceiver.CHUNK).put("chunk_count",1)
     .put("chunk_plain_sha256",JSONArray().put("x".repeat(43)))
   val out=ByteArrayOutputStream()
   NativeLargeDropReceiver.writeVerifiedPayload(NativeLargeDropReceiver.manifest(v),out,{true}){byteArrayOf(1,2,3)}
   assertArrayEquals(byteArrayOf(1,2,3),out.toByteArray())
 }
 @Test fun fileCanSpanChunkBoundaryWithoutChangingItsBytes(){
   val n=NativeLargeDropReceiver.CHUNK
   val entries=listOf(NativeLargeDropReceiver.Entry("first.bin",n.toLong()-1),NativeLargeDropReceiver.Entry("second.bin",3))
   val m=NativeLargeDropReceiver.Manifest("Orbit-files.zip",n.toLong()+2,2,listOf("a","b"),entries)
   val out=ByteArrayOutputStream()
   NativeLargeDropReceiver.writeVerifiedPayload(m,out,{true}) { index->
      if(index==0)ByteArray(n){if(it==n-1)7 else 1} else byteArrayOf(8,9)
   }
   ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip->
      assertEquals("01-first.bin",zip.nextEntry.name)
      val first=zip.readBytes()
      assertEquals(n-1,first.size)
      assertTrue(first.all{it==1.toByte()})
      assertEquals("02-second.bin",zip.nextEntry.name)
      assertArrayEquals(byteArrayOf(7,8,9),zip.readBytes())
      assertNull(zip.nextEntry)
   }
 }
}
