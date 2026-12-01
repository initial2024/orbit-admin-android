package de.kango99w.orbitadmin

import android.os.CancellationSignal
import android.content.pm.PackageManager
import java.security.MessageDigest
import androidx.core.content.ContextCompat
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CreateCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import androidx.fragment.app.FragmentActivity
import org.json.JSONObject

/**
 * Pre-wired but fail-closed WebAuthn/Passkey bridge.
 * Origin is set by the Android credential provider, NEVER user input.
 * Backend endpoints must verify challenge, RP ID, origin, UV, and signature.
 */
class NativeAdminPasskeyGateway(private val activity: FragmentActivity) {
    private val manager by lazy { CredentialManager.create(activity) }
    /** Only the currently installed, single-signer package can request native
     * credentials against the server's independently approved release digest. */
    fun matchesInstalledCertificate(response:JSONObject?):Boolean = try {
        val approved=response?.optString("release_cert_sha256").orEmpty()
        val info=activity.packageManager.getPackageInfo(activity.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        val signers=info?.apkContentsSigners
        val actual=signers?.singleOrNull()?.toByteArray()?.let {
            MessageDigest.getInstance("SHA-256").digest(it)
                .joinToString("") { byte -> "%02x".format(byte.toInt() and 255) }
        }
        certificateMatches(approved,actual)
    } catch (_:Exception) { false }

    companion object {
        fun certificateMatches(approved:String,actual:String?):Boolean =
            approved.matches(Regex("^[a-f0-9]{64}$")) && actual!=null && approved==actual
    }

    private var pending: CancellationSignal? = null
    fun cancel() { val signal=pending; pending=null; signal?.cancel() }
    private fun startSignal(): CancellationSignal {
        cancel()
        return CancellationSignal().also { pending=it }
    }
    private fun complete(signal: CancellationSignal, done:(JSONObject?,String?)->Unit, value:JSONObject?, error:String?) {
        if(pending !== signal || signal.isCanceled) return
        pending=null
        done(value,error)
    }

    data class Capability(val signIn:Boolean, val registration:Boolean) {
        companion object {
            fun parse(response:JSONObject?, packageId:String):Capability? {
                if(response==null ||
                    response.optString("protocol")!="webauthn-v1" ||
                    response.optString("rp_id")!="inbox.kango99w.de" ||
                    response.optString("android_package")!=packageId ||
                    response.opt("enabled")!=true ||
                    response.opt("assetlinks_ready")!=true ||
                    response.opt("signing_ready")!=true)
                    return null
                val login=response.opt("sign_in") as? Boolean ?: return null
                val register=response.opt("registration") as? Boolean ?: return null
                return if(login||register)Capability(login,register) else null
            }
        }
    }

    data class Challenge(val id:String,val requestJson:String) {
        companion object {
            private val IDENTIFIER=Regex("^[A-Za-z0-9_-]{20,128}$")
            fun parse(reply:JSONObject?, registration:Boolean):Challenge? {
                if(reply==null)return null
                val id=reply.opt("request_id") as? String ?: return null
                val publicKey=reply.optJSONObject("public_key") ?: return null
                val challenge=publicKey.opt("challenge") as? String ?: return null
                val rpId=if(registration) publicKey.optJSONObject("rp")?.optString("id")
                    else publicKey.optString("rpId")
                val verification=if(registration) publicKey.optJSONObject("authenticatorSelection")?.optString("userVerification")
                    else publicKey.optString("userVerification")
                if(rpId!="inbox.kango99w.de" || verification!="required")return null
                if(registration && (publicKey.optJSONObject("user") == null ||
                    publicKey.optJSONArray("pubKeyCredParams") == null ||
                    publicKey.optJSONObject("authenticatorSelection")?.optString("residentKey")!="required"))return null
                if(!registration && (publicKey.has("rp") || publicKey.has("user")))return null
                if(!IDENTIFIER.matches(id) || challenge.length !in 22..2048 ||
                    !challenge.matches(Regex("^[A-Za-z0-9_-]+$")))
                    return null
                return Challenge(id,publicKey.toString())
            }
        }
    }

    fun signIn(challenge:Challenge,done:(JSONObject?,String?)->Unit) {
        val signal=startSignal()
        val finish:(JSONObject?,String?)->Unit={value,error->complete(signal,done,value,error)}
        try { manager.getCredentialAsync(
            context=activity,
            request=GetCredentialRequest(listOf(
                GetPublicKeyCredentialOption(requestJson=challenge.requestJson)
            )),
            cancellationSignal=signal,
            executor=ContextCompat.getMainExecutor(activity),
            callback=object : CredentialManagerCallback<GetCredentialResponse,GetCredentialException> {
                override fun onResult(result:GetCredentialResponse) {
                    val credential=result.credential as? PublicKeyCredential
                    if(credential==null) {
                        finish(null,"系统未返回通行密钥，请使用原有登录方式。")
                        return
                    }
                    val response=try {
                        JSONObject(credential.authenticationResponseJson)
                    } catch (_:Exception) { null }
                    if(response==null) finish(null,"通行密钥响应格式不正确。")
                    else finish(JSONObject().put("request_id",challenge.id)
                        .put("credential",response),null)
                }
                override fun onError(e:GetCredentialException) {
                    finish(null,"未完成通行密钥验证；可继续使用原管理员登录。")
                }
            }
        ) } catch (_: Exception) { finish(null,"系统通行密钥服务暂不可用；原登录方式仍可使用。") }
    }

    fun register(challenge:Challenge,done:(JSONObject?,String?)->Unit) {
        val signal=startSignal()
        val finish:(JSONObject?,String?)->Unit={value,error->complete(signal,done,value,error)}
        try { manager.createCredentialAsync(
            context=activity,
            request=CreatePublicKeyCredentialRequest(requestJson=challenge.requestJson),
            cancellationSignal=signal,
            executor=ContextCompat.getMainExecutor(activity),
            callback=object : CredentialManagerCallback<CreateCredentialResponse,CreateCredentialException> {
                override fun onResult(result:CreateCredentialResponse) {
                    val credential=result as? CreatePublicKeyCredentialResponse
                    val response=try {
                        credential?.registrationResponseJson?.let { JSONObject(it) }
                    } catch (_:Exception) { null }
                    if(response==null) finish(null,"通行密钥注册响应格式不正确。")
                    else finish(JSONObject().put("request_id",challenge.id)
                        .put("credential",response),null)
                }
                override fun onError(e:CreateCredentialException) {
                    finish(null,"通行密钥尚未注册；原有管理员登录不受影响。")
                }
            }
        ) } catch (_: Exception) { finish(null,"系统通行密钥服务暂不可用；原登录方式仍可使用。") }
    }
}
