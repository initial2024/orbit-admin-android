package de.kango99w.orbitadmin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeAdminPasskeyCapabilityTest {
    @Test fun capabilityMustMatchExactProtocolOriginAndCurrentPackage() {
        val good=JSONObject()
            .put("enabled",true).put("protocol","webauthn-v1")
            .put("rp_id","inbox.kango99w.de")
            .put("android_package","de.kango99w.orbitadmin")
            .put("assetlinks_ready",true).put("signing_ready",true)
            .put("sign_in",true).put("registration",true)
        assertTrue(NativeAdminPasskeyGateway.Capability
            .parse(good,"de.kango99w.orbitadmin")!!.signIn)
        assertNull(NativeAdminPasskeyGateway.Capability.parse(good,"de.kango99w.orbitadmin.compactpreview"))
        for(key in listOf("assetlinks_ready","signing_ready","enabled")) {
            val bad=JSONObject(good.toString()).put(key,false)
            assertNull(NativeAdminPasskeyGateway.Capability.parse(bad,"de.kango99w.orbitadmin"))
        }
        assertNull(NativeAdminPasskeyGateway.Capability.parse(JSONObject(good.toString())
            .put("rp_id","kango99w.de"),"de.kango99w.orbitadmin"))
        for(key in listOf("enabled","assetlinks_ready","signing_ready","sign_in","registration")) {
            assertNull(key,NativeAdminPasskeyGateway.Capability.parse(JSONObject(good.toString()).put(key,"true"),"de.kango99w.orbitadmin"))
        }
    }

    @Test fun challengeMustCarryServerRequestIdAndPublicKey() {
        val good=JSONObject()
            .put("request_id","a".repeat(24))
            .put("public_key",JSONObject().put("challenge","b".repeat(32))
                .put("rpId","inbox.kango99w.de").put("userVerification","required"))
        assertNotNull(NativeAdminPasskeyGateway.Challenge.parse(good,false))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(JSONObject(good.toString()).put("request_id",1234567890123456789L),false))
        val bad=JSONObject(good.toString());bad.getJSONObject("public_key").put("challenge",JSONObject.NULL)
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(bad,false))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(
            JSONObject(good.toString()).put("request_id","short"),false))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(
            JSONObject(good.toString()).put("public_key",JSONObject()
                .put("challenge","b".repeat(32)).put("rpId","another.example").put("userVerification","required")),false))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(
            JSONObject(good.toString()).put("public_key",JSONObject()),false))
    }
    @Test fun passkeyErrorsAreSpecificButNeverExposeProviderText(){
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("androidx.credentials.TYPE_NO_CREDENTIAL",false).contains("没有找到"))
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("androidx.credentials.TYPE_GET_PUBLIC_KEY_CREDENTIAL_DOM_EXCEPTION/androidx.credentials.TYPE_SECURITY_ERROR",false).contains("安全关联"))
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("TYPE_USER_CANCELED",true).contains("取消"))
        assertFalse(NativeAdminPasskeyGateway.providerFeedback("arbitrary-secret-provider-message",false).contains("arbitrary"))
        assertTrue(NativeAdminPasskeyGateway.serverFeedback(409,"PASSKEY_NONE").contains("登记"))
        assertTrue(NativeAdminPasskeyGateway.serverFeedback(503,"PASSKEY_VERIFIER_NOT_READY").contains("尚未启用"))
        assertFalse(NativeAdminPasskeyGateway.serverFeedback(500,"private-debug-value").contains("private-debug-value"))
    }

    @Test fun enrollmentIsDistinctFromPublicCapabilities(){
        val data=JSONObject().put("protocol","orbit-passkey-enrollment-v1").put("ready",true).put("totp_ready",true).put("enrolled_count",0).put("registration_control_ready",false)
        assertEquals(0,NativeAdminPasskeyGateway.Enrollment.parse(data)?.count)
        assertFalse(NativeAdminPasskeyGateway.Enrollment.parse(data)!!.policyReady)
        assertNull(NativeAdminPasskeyGateway.Enrollment.parse(JSONObject(data.toString()).put("registration_control_ready",true)))
        assertNull(NativeAdminPasskeyGateway.Enrollment.parse(JSONObject(data.toString()).put("enrolled_count","1")))
        val ready=JSONObject(data.toString()).put("enrolled_count",1).put("registration_control_ready",true)
        assertTrue(NativeAdminPasskeyGateway.Enrollment.parse(ready)!!.policyReady)
        assertNull(NativeAdminPasskeyGateway.Enrollment.parse(JSONObject(ready.toString()).put("totp_ready",false)))
    }

    @Test fun diagnosticsExposeOnlyFixedCategories(){
        for((code,tag) in listOf("PASSKEY_CREDENTIAL_ID_REJECTED" to "[ID]","PASSKEY_CLIENT_DATA_ENCODING" to "[ENCODING]","PASSKEY_CLIENT_DATA_TYPE" to "[TYPE]","PASSKEY_CLIENT_DATA_CHALLENGE" to "[CHALLENGE]","PASSKEY_CLIENT_DATA_ORIGIN" to "[ORIGIN]","PASSKEY_CLIENT_DATA_CROSS_ORIGIN" to "[CROSS_ORIGIN]")){
            assertTrue(NativeAdminPasskeyGateway.serverFeedback(401,code).contains(tag))
        }
        assertFalse(NativeAdminPasskeyGateway.serverFeedback(401,"private-json-secret").contains("private-json-secret"))
    }

    @Test fun cancellationAndProviderStateAreNotServerRejections(){
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("TYPE_USER_CANCELED",true).contains("[PROVIDER_CANCEL]"))
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("TYPE_INVALID_STATE_ERROR",true).contains("[PROVIDER_STATE]"))
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("TYPE_NO_CREATE_OPTION",true).contains("[PROVIDER_NO_OPTION]"))
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("TYPE_INTERRUPTED",true).contains("[PROVIDER_INTERRUPTED]"))
        assertFalse(NativeAdminPasskeyGateway.providerFeedback("private-untrusted-message",true).contains("private-untrusted-message"))
    }

    @Test fun providerUnsupportedAndConfigurationAreIndependent(){
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("TYPE_PROVIDER_CONFIGURATION_EXCEPTION",true).contains("[PROVIDER_CONFIG]"))
        assertTrue(NativeAdminPasskeyGateway.providerFeedback("TYPE_UNSUPPORTED",true).contains("[PROVIDER_UNSUPPORTED]"))
    }
}
