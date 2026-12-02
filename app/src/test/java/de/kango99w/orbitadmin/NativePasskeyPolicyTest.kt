package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativePasskeyPolicyTest {
    private val pkg="de.kango99w.orbitadmin"
    @Test fun rejectsMissingOrWrongReleaseCertificate() {
        val cert="a".repeat(64)
        assertTrue(NativeAdminPasskeyGateway.certificateMatches(cert,cert))
        assertFalse(NativeAdminPasskeyGateway.certificateMatches(cert,"b".repeat(64)))
        assertFalse(NativeAdminPasskeyGateway.certificateMatches(cert,null))
        assertFalse(NativeAdminPasskeyGateway.certificateMatches("",""))
        assertFalse(NativeAdminPasskeyGateway.certificateMatches("A".repeat(64),cert))
    }
    @Test fun capabilityRequiresEveryReadinessGate() {
        fun fixture()=JSONObject().put("protocol","webauthn-v1")
            .put("rp_id","inbox.kango99w.de").put("android_package",pkg)
            .put("enabled",true).put("assetlinks_ready",true).put("signing_ready",true)
            .put("sign_in",true).put("registration",true)
        assertNotNull(NativeAdminPasskeyGateway.Capability.parse(fixture(),pkg))
        for(key in listOf("enabled","assetlinks_ready","signing_ready"))
            assertNull(NativeAdminPasskeyGateway.Capability.parse(fixture().put(key,false),pkg))
        assertNull(NativeAdminPasskeyGateway.Capability.parse(fixture(),"wrong.package"))
        assertNull(NativeAdminPasskeyGateway.Capability.parse(fixture().put("rp_id","example.test"),pkg))
        assertNull(NativeAdminPasskeyGateway.Capability.parse(fixture().put("sign_in",false).put("registration",false),pkg))
    }
    @Test fun challengeMustMatchCeremonyRpAndRequiredUserVerification() {
        val challenge="a".repeat(43)
        fun wrap(options:JSONObject)=JSONObject().put("request_id","b".repeat(43)).put("public_key",options)
        fun auth()=JSONObject().put("challenge",challenge).put("rpId","inbox.kango99w.de").put("userVerification","required")
        fun registration()=JSONObject().put("challenge",challenge)
            .put("rp",JSONObject().put("id","inbox.kango99w.de"))
            .put("user",JSONObject().put("id","YQ").put("name","fixture"))
            .put("pubKeyCredParams",JSONArray().put(JSONObject().put("type","public-key").put("alg",-7)))
            .put("authenticatorSelection",JSONObject().put("userVerification","required").put("residentKey","required"))
        assertNotNull(NativeAdminPasskeyGateway.Challenge.parse(wrap(auth()),false))
        assertNotNull(NativeAdminPasskeyGateway.Challenge.parse(wrap(registration()),true))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(wrap(auth()),true))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(wrap(registration()),false))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(wrap(auth().put("userVerification","preferred")),false))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(wrap(auth().put("rpId","example.test")),false))
        assertNull(NativeAdminPasskeyGateway.Challenge.parse(wrap(auth().put("challenge","short")),false))
    }
}
