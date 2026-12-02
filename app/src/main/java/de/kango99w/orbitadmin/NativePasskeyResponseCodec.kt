package de.kango99w.orbitadmin

import org.json.JSONObject
import java.util.Base64
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Canonicalize outer binary encodings without modifying any signed bytes. */
internal object NativePasskeyResponseCodec {
    data class Result(val value:JSONObject?,val error:String?)
    private fun encode(bytes:ByteArray)=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun decode(value:Any?,max:Int):ByteArray? {
        val str=value as? String?:return null
        if(str.length !in 1..((max+2)/3*4+2)||!str.matches(Regex("^[A-Za-z0-9_-]+={0,2}$")))return null
        return try {
            val bytes=Base64.getUrlDecoder().decode(str)
            bytes.takeIf{it.size in 1..max&&(str==encode(bytes)||str==Base64.getUrlEncoder().encodeToString(bytes))}
        }catch(_:IllegalArgumentException){null}
    }
    private fun fail(code:String)=Result(null,code)
    fun normalize(input:JSONObject,requestJson:String,registration:Boolean,expectedOrigin:String):Result {
        val id=decode(input.opt("id"),1024)?:return fail("PASSKEY_CREDENTIAL_ID_REJECTED")
        val raw=decode(input.opt("rawId"),1024)?:return fail("PASSKEY_CREDENTIAL_ID_REJECTED")
        if(!id.contentEquals(raw)||input.opt("type")!="public-key")return fail("PASSKEY_CREDENTIAL_ID_REJECTED")
        val response=input.optJSONObject("response")?:return fail("PASSKEY_CLIENT_DATA_ENCODING")
        val bytes=decode(response.opt("clientDataJSON"),4096)?:return fail("PASSKEY_CLIENT_DATA_ENCODING")
        val data=try{JSONObject(Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString())}
            catch(_:Exception){return fail("PASSKEY_CLIENT_DATA_ENCODING")}
        val challenge=try{JSONObject(requestJson).getString("challenge")}catch(_:Exception){return fail("PASSKEY_CLIENT_DATA_CHALLENGE")}
        if(data.opt("type")!=(if(registration)"webauthn.create" else "webauthn.get"))return fail("PASSKEY_CLIENT_DATA_TYPE")
        if(data.opt("challenge")!=challenge)return fail("PASSKEY_CLIENT_DATA_CHALLENGE")
        if(data.opt("origin")!=expectedOrigin)return fail("PASSKEY_CLIENT_DATA_ORIGIN")
        if((data.has("crossOrigin")&&data.opt("crossOrigin")!=false)||data.has("topOrigin"))return fail("PASSKEY_CLIENT_DATA_CROSS_ORIGIN")
        val result=JSONObject(input.toString())
        val out=result.getJSONObject("response")
        result.put("id",encode(id)).put("rawId",encode(raw))
        out.put("clientDataJSON",encode(bytes))
        val fields=if(registration)listOf("attestationObject" to 12288) else listOf("authenticatorData" to 4096,"signature" to 4096)
        for((field,max) in fields){
            val binary=decode(response.opt(field),max)?:return fail("PASSKEY_CLIENT_DATA_ENCODING")
            out.put(field,encode(binary))
        }
        if(!registration&&response.has("userHandle")&&!response.isNull("userHandle")){
            val binary=decode(response.opt("userHandle"),1024)?:return fail("PASSKEY_CLIENT_DATA_ENCODING")
            out.put("userHandle",encode(binary))
        }
        return Result(result,null)
    }
}
