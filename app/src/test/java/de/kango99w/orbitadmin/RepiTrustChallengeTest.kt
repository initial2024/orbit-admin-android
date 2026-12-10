package de.kango99w.orbitadmin
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64
class RepiTrustChallengeTest {
 @Test fun challengeBindsOriginPurposeDeviceAndId(){
  val id="A".repeat(43);val device="B".repeat(43);val origin="https://repi.example.test"
  val payload=listOf("repi-native-trust-v1",origin,"login",device,id,"C".repeat(43)).joinToString("\n").toByteArray()
  val json=JSONObject().put("challenge_id",id).put("payload",Base64.getUrlEncoder().withoutPadding().encodeToString(payload)).put("expires_in",120)
  assertArrayEquals(payload,RepiTrustChallenge.parse(json,origin,"login",device).payload)
  assertTrue(runCatching{RepiTrustChallenge.parse(json,origin,"enroll",null)}.isFailure)
  assertTrue(runCatching{RepiTrustChallenge.parse(json,"https://other.example.test","login",device)}.isFailure)
  assertTrue(runCatching{RepiTrustChallenge.parse(json,origin,"login","D".repeat(43))}.isFailure)
 }
}
