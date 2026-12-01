package de.kango99w.orbitadmin
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray
import java.util.Base64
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
}
