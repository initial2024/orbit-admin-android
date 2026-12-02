package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class PrivateSentReceiptTest {
 @Test fun recordsOnlyVerifiedAcceptanceAndDeduplicates(){
   val id="11111111-1111-4111-8111-111111111111"
   val ok=JSONObject().put("ok",true).put("id",id)
   fun receipt(status:Int,value:JSONObject)=PrivateSentReceipt.accepted(status,value,NativePrivateMailClient.SENDERS.first(),"a@example.test","subject","",1800000000000L)
   assertNull(receipt(503,ok));assertNull(receipt(200,JSONObject().put("ok","true").put("id",id)))
   val r=receipt(200,ok)!!;assertEquals(r,PrivateSentReceipt.parse(r.json()))
   assertEquals(listOf(r),PrivateSentReceipt.merge(listOf(r),r.copy(subject="different")))
   assertFalse(r.json().has("body"));assertFalse(r.json().has("bcc"))
 }
}
