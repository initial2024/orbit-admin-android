package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class InternalMailProtocolTest{
 @Test fun strictlySeparateInternalAndExternalReceipts(){
  val row=JSONObject().put("kind","orbit_internal").put("id","message-001").put("from","a@turn.xwx.me").put("to","b@turn.xwx.me").put("subject","hello").put("created_at",1000).put("expires_at",604801000)
  assertNotNull(InternalMailProtocol.item(row,false))
  assertNull(InternalMailProtocol.item(JSONObject(row.toString()).put("kind","external"),false))
  assertNull(InternalMailProtocol.item(row,true))
  val feed=JSONObject().put("kind","orbit_internal").put("items",org.json.JSONArray().put(row)).put("partial",false)
  assertNotNull(InternalMailProtocol.feed(feed,"b@turn.xwx.me","inbox"))
  assertNull(InternalMailProtocol.feed(feed,"a@turn.xwx.me","inbox"))
  assertNull(InternalMailProtocol.receipt(row))
  assertEquals("message-001",InternalMailProtocol.receipt(JSONObject(row.toString()).put("status","stored_internal").put("replayed",false)))
 }
 @Test fun exactRoutesOnly(){
  for(op in listOf("mailboxes","quota","inbox","sent","read","send")){
   val path=InternalMailProtocol.PREFIX+op
   assertTrue(NativeAdminClient.allows("POST",path))
   assertFalse(NativeAdminClient.allows("GET",path))
   assertFalse(NativeAdminClient.allows("POST",path+"?x=1"))
  }
  assertFalse(NativeAdminClient.allows("POST",InternalMailProtocol.PREFIX+"external"))
 }
}
