package de.kango99w.orbitadmin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ForwardEmailDomainPolicyTest {
    @Test fun domainValidation() {
        assertEquals("example.test",ForwardEmailDomainPolicy.normalize(" Example.TEST "))
        listOf("https://example.test","a@example.test","bad-.test","a..test","a.localhost","a.test/path","127.0.0.1").forEach{
            assertNull(ForwardEmailDomainPolicy.normalize(it))
        }
    }
    @Test fun mutationsRequireAuthoritativeStateAndOwnership() {
        fun s(state:String,managed:Boolean=true)=ForwardEmailDomainPolicy.State("example.test",state,null,managed)
        assertTrue(ForwardEmailDomainPolicy.permitted("register",s("absent",false),true))
        assertFalse(ForwardEmailDomainPolicy.permitted("register",s("absent",false),false))
        assertFalse(ForwardEmailDomainPolicy.permitted("register",s("pending"),true))
        assertFalse(ForwardEmailDomainPolicy.permitted("disable",s("active",false),true))
        assertTrue(ForwardEmailDomainPolicy.permitted("disable",s("active"),false))
        assertTrue(ForwardEmailDomainPolicy.permitted("reenable",s("disabled"),true))
        assertFalse(ForwardEmailDomainPolicy.permitted("reenable",s("disabled"),false))
        assertFalse(ForwardEmailDomainPolicy.permitted("reenable",s("pending"),true))
        assertFalse(ForwardEmailDomainPolicy.permitted("register",null,true))
    }
    @Test fun onlyMatchingAuthenticatedStatusCanExposeProbe() {
        val body=JSONObject("""{"domain_requests":[{"domain":"example.test","ingress":"forwardemail_webhook","state":"pending","verification_address":"v-0123456789abcdef01234567@example.test"}],"admin_domains":[]}""")
        val state=ForwardEmailDomainPolicy.lookup(body,"example.test")!!
        assertEquals("pending",state.state)
        assertNotNull(state.probe)
        body.getJSONArray("domain_requests").getJSONObject(0).put("verification_address","v-0123456789abcdef01234567@other.test")
        assertNull(ForwardEmailDomainPolicy.lookup(body,"example.test")!!.probe)
        body.getJSONArray("domain_requests").getJSONObject(0).put("state","active")
        assertEquals("active",ForwardEmailDomainPolicy.lookup(body,"example.test")!!.state)
        assertNull(ForwardEmailDomainPolicy.lookup(body,"example.test")!!.probe)
        assertEquals("absent",ForwardEmailDomainPolicy.lookup(body,"other.test")!!.state)
        assertNull(ForwardEmailDomainPolicy.lookup(JSONObject(),"example.test"))
    }
}
