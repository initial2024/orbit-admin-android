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
 @Test fun partialRecipientsAndSenderParsing(){
   val rows=listOf(PrivateContact("Alice","alice@example.com"),PrivateContact("Bob","bob@example.com"))
   assertEquals(rows.first(),PrivateContactPolicy.fromSender("Alice <ALICE@example.com>"))
   assertNull(PrivateContactPolicy.fromSender("a@example.com,b@example.com"))
   assertEquals(rows.first(),PrivateContactPolicy.suggestions(rows,"bob@example.com, al").single())
   assertEquals("bob@example.com, alice@example.com",PrivateContactPolicy.complete("bob@example.com, al","alice@example.com"))
 }
 @Test fun observedQuotaIsDistinctAndUnknownLimitIsNotUnlimited(){
   val now=1800000000000L
   val w=org.json.JSONObject().put("used",5).put("limit",org.json.JSONObject.NULL).put("remaining",org.json.JSONObject.NULL).put("resets_at","2028-01-01T00:00:00Z")
   val data=org.json.JSONObject().put("v",1).put("scope","orbit_observed").put("checked_at",now)
       .put("provider_quota_verified",false).put("partial",true).put("counting_basis","accepted_recipient_units")
       .put("scheduled_monthly",1).put("daily",w).put("monthly",w)
   val parsed=PrivateQuota.parse(data,now)!!
   assertTrue(parsed.observed);assertNull(parsed.daily.limit);assertNull(parsed.daily.received)
   data.put("provider_quota_verified",true);assertNull(PrivateQuota.parse(data,now))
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
