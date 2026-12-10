package de.kango99w.orbitadmin

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

internal data class RepiTrustChallenge(val id:String,val payload:ByteArray){
    companion object{
        fun parse(j:JSONObject,origin:String,purpose:String,device:String?):RepiTrustChallenge{
            val id=j.opt("challenge_id") as? String?:throw RepiApiFailure("TRUST_CHALLENGE_INVALID")
            val encoded=j.opt("payload") as? String?:throw RepiApiFailure("TRUST_CHALLENGE_INVALID")
            if(!id.matches(Regex("[A-Za-z0-9_-]{43}"))||!encoded.matches(Regex("[A-Za-z0-9_-]{1,1024}"))||j.opt("expires_in")!=120)
                throw RepiApiFailure("TRUST_CHALLENGE_INVALID")
            val payload=java.util.Base64.getUrlDecoder().decode(encoded)
            val parts=payload.toString(Charsets.US_ASCII).split("\n")
            if(parts.size!=6||parts.take(5)!=listOf("repi-native-trust-v1",origin,purpose,device?:"-",id)||!parts[5].matches(Regex("[A-Za-z0-9_-]{43}")))
                throw RepiApiFailure("TRUST_CHALLENGE_INVALID")
            return RepiTrustChallenge(id,payload)
        }
    }
}
internal class RepiTrustedDeviceStore(context:Context,private val origin:String){
    data class Device(val id:String,val alias:String,val expiry:Long)
    data class Prepared(val alias:String,val publicKey:String)
    private val prefs=context.applicationContext.getSharedPreferences("repi_native_trust_v1",Context.MODE_PRIVATE)
    private val prefix="repi_trust_v1_"
    private fun ks()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    private fun encode(bytes:ByteArray)=Base64.encodeToString(bytes,Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun validAlias(alias:String)=alias.matches(Regex("repi_trust_v1_[a-f0-9]{32}"))
    @Synchronized fun current():Device?=runCatching{
        val raw=prefs.getString("binding",null)?:return null
        val j=JSONObject(raw);val id=j.getString("id");val alias=j.getString("alias");val expiry=j.getLong("expiry")
        if(j.getString("origin")!=origin||!id.matches(Regex("[A-Za-z0-9_-]{43}"))||!validAlias(alias)||expiry<=System.currentTimeMillis()/1000||!ks().containsAlias(alias))null
        else Device(id,alias,expiry)
    }.getOrNull()
    @Synchronized fun prepare():Prepared{
        require(RepiNativeApi.validateOrigin(origin)==origin)
        require(current()==null)
        clear()
        val alias=prefix+java.util.UUID.randomUUID().toString().replace("-","")
        val key=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore").apply{
            initialize(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256).build())
        }.generateKeyPair()
        return Prepared(alias,encode(key.public.encoded))
    }
    @Synchronized fun sign(alias:String,payload:ByteArray):String{
        require(validAlias(alias)&&payload.size in 1..768)
        val key=ks().getKey(alias,null) as java.security.PrivateKey
        return encode(Signature.getInstance("SHA256withECDSA").apply{initSign(key);update(payload)}.sign())
    }
    @Synchronized fun save(alias:String,id:String,expiry:Long):Boolean{
        val now=System.currentTimeMillis()/1000
        if(!validAlias(alias)||!id.matches(Regex("[A-Za-z0-9_-]{43}"))||expiry<=now||expiry>now+7*86400L+120||!ks().containsAlias(alias))return false
        return prefs.edit().putString("binding",JSONObject().put("origin",origin).put("alias",alias).put("id",id).put("expiry",expiry).toString()).commit()
    }
    @Synchronized fun discard(alias:String){if(validAlias(alias))runCatching{ks().deleteEntry(alias)}}
    @Synchronized fun clear(){
        val alias=runCatching{JSONObject(prefs.getString("binding",null)?:"{}").optString("alias")}.getOrDefault("")
        prefs.edit().remove("binding").commit()
        discard(alias)
    }
}
