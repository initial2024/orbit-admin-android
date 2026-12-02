package de.kango99w.orbitadmin
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
class NativeTransferReadPolicyTest {
 @Test fun unknownPlanAndIncoherentCapacityAreDistinct(){
   val now=1800000000000L
   val v=JSONObject().put("limit_bytes",100).put("used_bytes",30).put("remaining_bytes",70)
       .put("active_storage",JSONObject().put("limit_bytes",50).put("used_bytes",10).put("remaining_bytes",40))
       .put("checked_at",now).put("product",JSONObject.NULL)
   assertEquals(70L,NativeTransferReadPolicy.quota(v,now)!!.sharedRemaining)
   assertNull(NativeTransferReadPolicy.quota(v,now)!!.accountRemaining)
   v.put("remaining_bytes",71);assertNull(NativeTransferReadPolicy.quota(v,now))
 }
 @Test fun rejectsInvalidAndDuplicateOwnedRows(){
   val now=1800000000000L
   val r=JSONObject().put("id","a".repeat(24)).put("created_at",now-100).put("expires_at",now+1000)
       .put("status","ready").put("plain_bytes",123).put("chunk_count",1).put("uploaded_chunks",1).put("downloads_remaining",2)
   val v=JSONObject().put("items",JSONArray().put(r))
   assertEquals(1,NativeTransferReadPolicy.owned(v,now)!!.size)
   v.put("items",JSONArray().put(r).put(r));assertNull(NativeTransferReadPolicy.owned(v,now))
 }
}
