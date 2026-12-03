package de.kango99w.orbitadmin

import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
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
        // Only sanitized, fixed categories; never surface provider messages or credential data.
        fun providerFeedback(type:String,registration:Boolean):String {
            val category=type.substringAfterLast('/').substringAfterLast('.').uppercase(java.util.Locale.ROOT)
            return when {
                category.contains("USER_CANCELED")||category.contains("CANCELLATION") -> "系统凭证操作已取消 [PROVIDER_CANCEL]。如未主动取消，请检查默认密码管理器；也可在系统浏览器登记。"
                category.contains("INVALID_STATE") -> "系统报告凭证状态冲突 [PROVIDER_STATE]；请核对已保存的此域名通行密钥。"
                category.contains("NO_CREATE_OPTION") -> "系统没有可用的凭证创建选项 [PROVIDER_NO_OPTION]；请检查默认密码管理器。"
                category.contains("NO_CREDENTIAL") -> "系统没有找到匹配此邮箱域名的通行密钥；请使用密码＋2FA 登录后登记。"
                category.contains("SECURITY_ERROR") -> "系统拒绝凭证安全关联；请核对原签名、邮箱域名关联及系统凭证服务。"
                category.contains("NOT_ALLOWED") -> "系统未允许本次通行密钥操作 [PROVIDER_NOT_ALLOWED]，可能已取消或超时。"
                category.contains("PROVIDER_CONFIGURATION") -> "系统凭证提供方配置异常 [PROVIDER_CONFIG]；可打开系统凭证设置。"
                category.contains("UNSUPPORTED") -> "当前系统凭证调用不受支持 [PROVIDER_UNSUPPORTED]；网页通行密钥仍可独立使用。"
                category.contains("INTERRUPTED") -> "系统凭证操作已中断 [PROVIDER_INTERRUPTED]，可手动重新发起。"
                else -> if(registration)"通行密钥尚未注册；原有管理员登录不受影响。" else "未完成通行密钥验证；可继续使用原管理员登录。"
            }
        }
        fun serverFeedback(status:Int,code:String):String = when(code){
            "PASSKEY_CHALLENGE_EXPIRED_OR_CHANGED" -> "本次登记挑战已失效或会话变化；请返回安全中心重新发起。"
            "PASSKEY_CLIENT_DATA_REJECTED" -> "服务器拒绝凭证来源或挑战；请核对本机凭证服务。"
            "PASSKEY_CREDENTIAL_ID_REJECTED" -> "凭证编号格式不匹配 [ID]；请检查系统凭证提供方。"
            "PASSKEY_CLIENT_DATA_ENCODING" -> "系统凭证返回的数据编码不符合协议 [ENCODING]。"
            "PASSKEY_CLIENT_DATA_TYPE" -> "系统凭证操作类型不匹配 [TYPE]。"
            "PASSKEY_CLIENT_DATA_CHALLENGE" -> "系统凭证返回的挑战与本次请求不一致 [CHALLENGE]。"
            "PASSKEY_CLIENT_DATA_ORIGIN" -> "系统凭证来源与已批准 APK 签名不一致 [ORIGIN]；请使用系统浏览器登记，勿卸载应用。"
            "PASSKEY_CLIENT_DATA_CROSS_ORIGIN" -> "系统凭证包含不允许的跨来源上下文 [CROSS_ORIGIN]。"
            "PASSKEY_STORAGE_UNCONFIRMED" -> "系统可能已创建凭证，但服务器未确认登记；请检查登记状态。"
            "PASSKEY_NONE" -> "此管理员尚无可用通行密钥；请先使用密码＋2FA 登录并登记。"
            "PASSKEY_VERIFIER_NOT_READY" -> "服务端通行密钥验证尚未启用。"
            "PASSKEY_TOTP_REQUIRED" -> "管理员需先配置两步验证。"
            "ADMIN_CURRENT_PASSWORD_INVALID","ADMIN_TOTP_INVALID" -> "管理员身份复核未通过，请检查当前密码与动态码。"
            "ADMIN_TEMPORARILY_LOCKED" -> "管理员暂时被锁定，请勿重复尝试。"
            "ADMIN_RATE_LIMITED" -> "通行密钥请求已限流，请稍后手动重试。"
            "PASSKEY_REVISION_CHANGED" -> "管理员安全配置或会话已变化，请重新核验。"
            "PASSKEY_REGISTRATION_REJECTED","PASSKEY_AUTHENTICATION_REJECTED" -> "服务器拒绝本次凭证证明，请重新发起或使用密码＋2FA。"
            else -> "通行密钥操作未完成（HTTP $status）；原登录方式仍可使用。"
        }
        fun certificateMatches(approved:String,actual:String?):Boolean =
            approved.matches(Regex("^[a-f0-9]{64}$")) && actual!=null && approved==actual
    }

    private val handler=Handler(Looper.getMainLooper())
    private var pending: CancellationSignal? = null
    private var timeout:Runnable?=null
    private fun clearTimer(){timeout?.let{handler.removeCallbacks(it)};timeout=null}
    fun cancel() { val signal=pending; pending=null; clearTimer(); signal?.cancel() }
    private fun startSignal(done:(JSONObject?,String?)->Unit): CancellationSignal {
        cancel()
        val signal=CancellationSignal()
        pending=signal
        val task=Runnable{
            if(pending===signal){
                pending=null;timeout=null
                signal.cancel()
                done(null,"应用等待系统凭证超时 [APP_TIMEOUT]，请手动重新发起。")
            }
        }
        timeout=task
        handler.postDelayed(task,85_000L)
        return signal
    }
    private fun complete(signal: CancellationSignal, done:(JSONObject?,String?)->Unit, value:JSONObject?, error:String?) {
        if(pending !== signal || signal.isCanceled) return
        pending=null
        clearTimer()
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

    data class Enrollment(val count:Int,val policyReady:Boolean,val totpReady:Boolean) {
        companion object {
            fun parse(response:JSONObject?):Enrollment? {
                if(response?.optString("protocol")!="orbit-passkey-enrollment-v1")return null
                val raw=response.opt("enrolled_count") as? Number ?: return null
                val count=raw.toInt()
                if(count !in 0..6||raw.toDouble()!=count.toDouble())return null
                val ready=response.opt("ready") as? Boolean?:return null
                val totp=response.opt("totp_ready") as? Boolean?:return null
                val policy=response.opt("registration_control_ready") as? Boolean?:return null
                if((count>0&&!totp)||(policy&&(!ready||!totp||count==0)))return null
                return Enrollment(count,policy,totp)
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

    private fun installedOrigin():String?=try {
        activity.packageManager.getPackageInfo(activity.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.singleOrNull()?.toByteArray()?.let {
            "android:apk-key-hash:"+java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256").digest(it))
        }
    }catch(_:Exception){null}

    private fun verifiedProviderResponse(response:JSONObject?,challenge:Challenge,registration:Boolean,
        finish:(JSONObject?,String?)->Unit) {
        val origin=installedOrigin()
        if(response==null||origin==null){finish(null,"系统凭证响应或应用签名无法核验。");return}
        val normalized=NativePasskeyResponseCodec.normalize(response,challenge.requestJson,registration,origin)
        val value=normalized.value
        if(value==null)finish(null,serverFeedback(400,normalized.error.orEmpty()))
        else finish(JSONObject().put("request_id",challenge.id).put("credential",value),null)
    }

    fun signIn(challenge:Challenge,done:(JSONObject?,String?)->Unit) {
        if(!activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) ||
            activity.isFinishing || activity.isDestroyed){
            done(null,"应用已不在前台 [APP_NOT_RESUMED]；请返回邮箱后手动重新发起。")
            return
        }
        if(pending!=null){done(null,"已有系统凭证操作 [APP_BUSY]；请完成或取消后再试。");return}
        val started=android.os.SystemClock.elapsedRealtime()
        val signal=startSignal(done)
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
                    verifiedProviderResponse(response,challenge,false,finish)
                }
                override fun onError(e:GetCredentialException) {
                    finish(null,providerFeedback(e.type,false)+"（"+(android.os.SystemClock.elapsedRealtime()-started).coerceIn(0,120_000)+" ms）")
                }
            }
        ) } catch (_: Exception) { finish(null,"系统通行密钥服务暂不可用；原登录方式仍可使用。") }
    }

    fun register(challenge:Challenge,done:(JSONObject?,String?)->Unit) {
        if(!activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) ||
            activity.isFinishing || activity.isDestroyed){
            done(null,"应用已不在前台 [APP_NOT_RESUMED]；请返回邮箱后手动重新发起。")
            return
        }
        if(pending!=null){done(null,"已有系统凭证操作 [APP_BUSY]；请完成或取消后再试。");return}
        val started=android.os.SystemClock.elapsedRealtime()
        val signal=startSignal(done)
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
                    verifiedProviderResponse(response,challenge,true,finish)
                }
                override fun onError(e:CreateCredentialException) {
                    finish(null,providerFeedback(e.type,true)+"（"+(android.os.SystemClock.elapsedRealtime()-started).coerceIn(0,120_000)+" ms）")
                }
            }
        ) } catch (_: Exception) { finish(null,"系统通行密钥服务暂不可用；原登录方式仍可使用。") }
    }
}
