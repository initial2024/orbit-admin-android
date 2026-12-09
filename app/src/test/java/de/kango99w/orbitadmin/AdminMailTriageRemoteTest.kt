package de.kango99w.orbitadmin
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
class AdminMailTriageRemoteTest {
    @Test fun verifiesOwnerAndRevision(){
        val value=JSONObject().put("owner","owner").put("revision",1)
            .put("spam",JSONArray()).put("blocked",JSONArray(listOf("a@example.com")))
        val reply=NativeAdminClient.Reply(200,value)
        assertNotNull(AdminMailTriageRemote.parse(reply,"owner"))
        assertNull(AdminMailTriageRemote.parse(reply,"other"))
        assertNull(AdminMailTriageRemote.parse(NativeAdminClient.Reply(409,value),"owner"))
        value.put("revision",0)
        assertNull(AdminMailTriageRemote.parse(reply,"owner"))
    }
    @Test fun onlyExactRouteIsAllowed(){
        assertTrue(NativeAdminClient.allows("GET",AdminMailTriageRemote.PATH))
        assertTrue(NativeAdminClient.allows("POST",AdminMailTriageRemote.PATH))
        assertFalse(NativeAdminClient.allows("DELETE",AdminMailTriageRemote.PATH))
        assertFalse(NativeAdminClient.allows("GET",AdminMailTriageRemote.PATH+"/other"))
    }
}
