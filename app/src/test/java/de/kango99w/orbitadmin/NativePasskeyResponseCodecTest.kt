package de.kango99w.orbitadmin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class NativePasskeyResponseCodecTest {
    private val origin="android:apk-key-hash:"+Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32){1})
    private val challenge=Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32){2})
    private val request=JSONObject().put("challenge",challenge).toString()
    private fun padded(bytes:ByteArray)=Base64.getUrlEncoder().encodeToString(bytes)
    private fun input(data:JSONObject=JSONObject().put("origin",origin).put("challenge",challenge).put("type","webauthn.create")):JSONObject {
        val id=ByteArray(32){3}
        return JSONObject().put("id",padded(id)).put("rawId",padded(id).trimEnd('=')).put("type","public-key")
            .put("response",JSONObject().put("clientDataJSON",padded(data.toString().toByteArray()))
                .put("attestationObject",padded(byteArrayOf(5,6))))
    }
    @Test fun canonicalizesOuterPaddingWithoutChangingSignedBytes(){
        val original=input()
        val normalized=NativePasskeyResponseCodec.normalize(original,request,true,origin).value!!
        assertEquals(normalized.getString("id"),normalized.getString("rawId"))
        assertFalse(normalized.getString("id").contains("="))
        assertArrayEquals(Base64.getUrlDecoder().decode(original.getJSONObject("response").getString("clientDataJSON")),
            Base64.getUrlDecoder().decode(normalized.getJSONObject("response").getString("clientDataJSON")))
        assertArrayEquals(byteArrayOf(5,6),Base64.getUrlDecoder().decode(normalized.getJSONObject("response").getString("attestationObject")))
        assertTrue(original.getString("id").endsWith("="))
    }
    @Test fun rejectsForeignOriginChallengeCrossOriginAndDifferentId(){
        val wrong=JSONObject().put("origin","https://inbox.kango99w.de").put("challenge",challenge).put("type","webauthn.create")
        assertEquals("PASSKEY_CLIENT_DATA_ORIGIN",NativePasskeyResponseCodec.normalize(input(wrong),request,true,origin).error)
        wrong.put("origin",origin).put("challenge","other")
        assertEquals("PASSKEY_CLIENT_DATA_CHALLENGE",NativePasskeyResponseCodec.normalize(input(wrong),request,true,origin).error)
        wrong.put("challenge",challenge).put("crossOrigin",true)
        assertEquals("PASSKEY_CLIENT_DATA_CROSS_ORIGIN",NativePasskeyResponseCodec.normalize(input(wrong),request,true,origin).error)
        assertEquals("PASSKEY_CREDENTIAL_ID_REJECTED",NativePasskeyResponseCodec.normalize(input().put("rawId","AA"),request,true,origin).error)
    }
    @Test fun assertionBytesArePreserved(){
        val data=JSONObject().put("origin",origin).put("challenge",challenge).put("type","webauthn.get")
        val original=input(data)
        val response=original.getJSONObject("response")
        response.remove("attestationObject")
        response.put("authenticatorData",padded(byteArrayOf(1,2))).put("signature",padded(byteArrayOf(3,4))).put("userHandle",JSONObject.NULL)
        val normalized=NativePasskeyResponseCodec.normalize(original,request,false,origin).value!!.getJSONObject("response")
        assertArrayEquals(byteArrayOf(3,4),Base64.getUrlDecoder().decode(normalized.getString("signature")))
        assertTrue(normalized.isNull("userHandle"))
    }
}
