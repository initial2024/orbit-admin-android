package de.kango99w.orbitadmin
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
class NativeAttachmentPolicyTest {
 @Test fun oldMailIsNotEmptyAndManifestIsBoundToMessage(){
  val v=JSONObject().put("mailbox_id","b1").put("id","m1").put("state","not_retained").put("attachments",JSONArray())
  assertFalse(NativeAttachmentPolicy.list(v,"b1","m1")!!.retained)
  assertNull(NativeAttachmentPolicy.list(v,"other","m1"))
  val a=JSONObject().put("id","a1").put("name","file.pdf").put("size_bytes",3)
  v.put("state","retained").put("omitted",1).put("attachments",JSONArray().put(a))
  assertEquals(1,NativeAttachmentPolicy.list(v,"b1","m1")!!.omitted)
  a.put("name","../file.pdf");assertNull(NativeAttachmentPolicy.list(v,"b1","m1"))
 }
}
