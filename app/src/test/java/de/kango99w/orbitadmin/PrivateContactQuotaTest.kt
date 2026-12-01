package de.kango99w.orbitadmin
import org.junit.Assert.*
import org.junit.Test
class PrivateContactQuotaTest {
 @Test fun contactValidationAndDeduplication(){
   assertEquals("a@example.com",PrivateContactPolicy.normalize("Alice"," A@EXAMPLE.COM ")!!.email)
   assertNull(PrivateContactPolicy.normalize("A","a@example.com,b@example.com"))
   assertNull(PrivateContactPolicy.normalize("A","a@example.com;"))
   assertEquals("A@example.com, b@example.com",PrivateContactPolicy.append("A@example.com","b@example.com"))
   assertEquals("A@example.com",PrivateContactPolicy.append("A@example.com","a@example.com"))
   assertFalse(PrivateContactPolicy.valid(listOf(PrivateContact("A","a@example.com"),PrivateContact("B","a@example.com"))))
 }
 @Test fun quotaRequiresVerifiedNumbersAndNeverInventsRemaining(){
   val now=1800000000000L
   val w=org.json.JSONObject().put("used",10).put("sent",8).put("received",2).put("limit",100).put("remaining",90).put("resets_at","2028-01-01T00:00:00Z")
   val data=org.json.JSONObject().put("v",1).put("scope","resend_account").put("checked_at",now).put("daily",w).put("monthly",w)
   assertEquals(100L,PrivateQuota.parse(data,now)!!.daily.limit)
   w.put("remaining",99)
   assertNull(PrivateQuota.parse(data,now))
   w.put("limit",org.json.JSONObject.NULL).put("remaining",org.json.JSONObject.NULL)
   assertNull(PrivateQuota.parse(data,now)!!.daily.limit)
   assertNull(PrivateQuota.parse(data,now+700000))
 }
}
