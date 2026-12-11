package de.kango99w.orbitadmin

import android.content.Context
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

/**
 * Revocable account-only mail read, separate from website cookies and admin sessions.
 * The backend feature is disabled by default; never silently substitute WebView cookies.
 */
class NativeDeviceClient(context: Context) {
    private val prefs = context.getSharedPreferences("orbit_native_device_v1", Context.MODE_PRIVATE)
    private val pushPrefs = context.getSharedPreferences("orbit_push", Context.MODE_PRIVATE)
    // In-flight HTTPS responses must not install grants after the app is locked.
    private val loginCommitGate = AdminCookieCommitGate()
    companion object {
        private const val ALIAS = "orbit_mail_device_p256_v1"
        private const val ORIGIN = "https://inbox.kango99w.de"
        private const val EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        private val DEVICE_ID = Regex("^[a-fA-F0-9-]{36}$")
        private val ENDPOINT = Regex(
            "^/api/account/native-device/(?:mailboxes(?:/[A-Za-z0-9_-]{1,128}/messages(?:/[A-Za-z0-9_-]{1,128}(?:/qr-images|/attachments(?:/[A-Za-z0-9_-]{1,128})?)?)?)?|glyphs/(?:status|collections)|transfers/(?:quota|owned)|internal-mail/status)$"
        )
    }

    data class Response(val status: Int, val value: JSONObject?, val error: String? = null)

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun existingKey(): KeyPair? {
        val key = keyStore()
        val privateKey = key.getKey(ALIAS, null) as? java.security.PrivateKey ?: return null
        val publicKey = key.getCertificate(ALIAS)?.publicKey ?: return null
        return KeyPair(publicKey, privateKey)
    }

    private fun getOrCreateKey(): KeyPair {
        existingKey()?.let { return it }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKeyPair()
    }

    private fun base64(value: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value)

    private fun nonce(): String = ByteArray(24).also { SecureRandom().nextBytes(it) }.let(::base64)

    private fun sign(payload: String): String {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(getOrCreateKey().private)
        signer.update(payload.toByteArray(Charsets.UTF_8))
        return base64(P256SignatureFormat.derToP1363(signer.sign()))
    }

    /**
     * Passed to the *existing first-party website only* after a user action.
     * The website issues the session-authenticated pairing API request.
     * Password/TOTP fields are never stored by the APK.
     */
    fun createPairPayload(label: String, password: String, totp: String): JSONObject {
        require(label.length in 1..60 && !label.contains('\n') && !label.contains('\r'))
        val n = nonce()
        val stamp = System.currentTimeMillis()
        val body = "orbit-native-pair-v1\n$n\n$stamp\n$label"
        return JSONObject()
            .put("v", 1)
            .put("action", "native_device_pair")
            .put("public_key", base64(getOrCreateKey().public.encoded))
            .put("signature", sign(body))
            .put("nonce", n)
            .put("stamp", stamp)
            .put("label", label)
            .put("totp_code", totp)
            .put("current_password", password)
    }

    /** Build an exact JSON credential packet. Do not transmit WebView bridge-only keys. */
    fun createNativeLoginPayload(email: String, password: String, totp: String, label: String): JSONObject =
        createPairPayload(label, password, totp).apply {
            remove("v")
            remove("action")
            put("email", email.trim().lowercase(java.util.Locale.ROOT))
        }

    /**
     * True native first-party account sign-in. One password + (if enabled) one
     * TOTP produces a revocable Keystore-bound device grant. Never opens WebView,
     * stores a password, stores an account cookie, or receives admin privileges.
     */
    fun login(email: String, password: String, totp: String, label: String,
              loginEpoch: Long = snapshotLoginEpoch()): Response {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Native login on UI thread" }
        val trimmed = email.trim().lowercase(java.util.Locale.ROOT)
        if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(trimmed) ||
            trimmed.length > 320 || password.length !in 8..128 ||
            label.isBlank() || label.length > 60 ||
            label.contains('\n') || label.contains('\r')) {
            return Response(400, null, "NATIVE_LOGIN_INPUT_INVALID")
        }
        // A login queued before lock must not begin HTTP or persist a device grant.
        if (!loginCommitGate.isCurrent(loginEpoch))
            return Response(499, null, "NATIVE_LOGIN_CANCELLED")
        // AndroidKeyStore can fail before any HTTPS request (e.g. secure hardware
        // unavailable). Never leave the Compose login spinner stuck or misreport
        // a local signer failure as a server authorization failure.
        val body = try {
            createNativeLoginPayload(trimmed, password, totp, label)
                .toString().toByteArray(Charsets.UTF_8)
        } catch (_: Exception) {
            return Response(503, null, "NATIVE_KEYSTORE_UNAVAILABLE")
        }
        if (body.size > 7000) return Response(400, null, "NATIVE_LOGIN_INPUT_INVALID")
        var connection: HttpsURLConnection? = null
        return try {
            connection = URL("$ORIGIN/api/account/native-device/login")
                .openConnection() as HttpsURLConnection
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = "POST"
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.doOutput = true
            connection.setRequestProperty("Origin", ORIGIN)
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream
                         else connection.errorStream ?: return Response(code, null, "HTTP_$code")
            val value = try { stream.use { input ->
                val limit = 8192
                val buffer = ByteArray(limit + 1)
                var count = 0
                while (count < buffer.size) {
                    val n = input.read(buffer, count, buffer.size - count)
                    if (n < 0) break
                    count += n
                }
                if (count > limit) throw IOException("Native login response too large")
                JSONObject(String(buffer, 0, count, Charsets.UTF_8))
            } } catch (_: org.json.JSONException) {
                return Response(code, null, "NATIVE_NON_JSON_RESPONSE")
            } catch (_: IOException) {
                return Response(code, null, "NATIVE_RESPONSE_READ_FAILED")
            }
            if (code == 201 && value.optString("scope") == "account_mail_read") {
                return if (completeLoginGrant(loginEpoch, value.optString("device_id"),
                        value.optLong("expires_at"))) Response(201, value)
                else Response(499, null, "NATIVE_LOGIN_BINDING_REJECTED")
            }
            Response(code, value, value.optString("error", "NATIVE_LOGIN_FAILED"))
        } catch (_: Exception) {
            Response(503, null, "NATIVE_NETWORK_UNAVAILABLE")
        } finally {
            connection?.disconnect()
        }
    }

    /** Lock, local sign-out and account reset cancel unfinished login commits. */
    fun cancelPendingLogin() = loginCommitGate.invalidate()

    internal fun snapshotLoginEpoch(): Long = loginCommitGate.snapshot()

    /** Atomic grant persistence relative to a concurrent lock or sign-out. */
    internal fun completeLoginGrant(epoch: Long, deviceId: String, expiresAt: Long): Boolean {
        var stored = false
        val current = loginCommitGate.commitIfCurrent(epoch) {
            stored = completePair(deviceId, expiresAt)
        }
        return current && stored
    }

    fun completePair(deviceId: String, expiresAt: Long): Boolean {
        if (!DEVICE_ID.matches(deviceId) || expiresAt <= System.currentTimeMillis() ||
            existingKey() == null) return false
        return prefs.edit().clear().putString("device_id", deviceId)
            .putLong("expires_at", expiresAt).commit()
    }

    fun isBound(): Boolean = currentId() != null

    fun currentId(): String? {
        val id = prefs.getString("device_id", null) ?: return null
        val valid = DEVICE_ID.matches(id) && prefs.getLong("expires_at", 0L) > System.currentTimeMillis()
        if (!valid || existingKey() == null) {
            prefs.edit().clear().apply()
            return null
        }
        return id
    }

    fun localExpiry(): Long = prefs.getLong("expires_at", 0L)

    fun clearLocalBinding() {
        cancelPendingLogin()
        // Local-only sign-out cannot prove server revocation. Immediately disable
        // delivery on this device even if a remote FCM registration still exists.
        pushPrefs.edit().putBoolean("opt_in", false).commit()
        prefs.edit().clear().commit()
        keyStore().deleteEntry(ALIAS)
    }

    /** Execute off the Android main thread. No redirects and no Cookie header. */
    fun fetch(path: String, inboxSnapshot: String? = null): Response = perform(path, "GET", inboxSnapshot)

    /** Signed server-side revocation, only an explicit user action should call this. */
    fun revokeSelf(): Response = perform("/api/account/native-device/revoke-self", "POST")

    /** Native push registration is signed over the exact JSON bytes; no site cookies. */
    fun registerPush(installationId: String, token: String): Response {
        if (!Regex("^[A-Za-z0-9_-]{16,72}$").matches(installationId) ||
            !Regex("^[A-Za-z0-9:_~.-]{40,4096}$").matches(token))
            return Response(400, null, "PUSH_INPUT_INVALID")
        return signedPushMutation("register",
            JSONObject().put("installation_id", installationId).put("token", token))
    }

    fun revokePush(installationId: String): Response {
        if (!Regex("^[A-Za-z0-9_-]{16,72}$").matches(installationId))
            return Response(400, null, "PUSH_INPUT_INVALID")
        return signedPushMutation("revoke", JSONObject().put("installation_id", installationId))
    }

    private fun signedPushMutation(action: String, payload: JSONObject): Response {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Native push HTTP on UI thread" }
        if (action !in setOf("register", "revoke")) return Response(400, null, "PUSH_ACTION_INVALID")
        return signedJsonMutation("/api/account/native-device/push/$action",payload)
    }

    fun searchMail(query:String,expectedDevice:String?):Response {
        if(expectedDevice==null||query.trim().length !in 2..100)return Response(400,null,"NATIVE_SEARCH_INPUT")
        return signedJsonMutation("/api/account/native-device/mail-search",JSONObject().put("query",query.trim()),expectedDevice)
    }

    fun createTransfer(payload:JSONObject):Response =
        signedJsonMutation("/api/account/native-device/transfers/create",payload)

    fun deleteTransfer(id:String):Response {
        if(!id.matches(Regex("^[A-Za-z0-9_-]{20,64}$")))return Response(400,null,"NATIVE_TRANSFER_INPUT")
        return signedJsonMutation("/api/account/native-device/transfers/delete",JSONObject().put("id",id))
    }

    fun deleteMail(kind:String,mailbox:String,message:String?,password:String,totp:String,device:String):Response {
        val safe=Regex("^[A-Za-z0-9_-]{1,128}$")
        if(kind !in setOf("mailbox","message")||!safe.matches(mailbox)||
            (kind=="message"&&(message==null||!safe.matches(message)))||
            (kind=="mailbox"&&message!=null))return Response(400,null,"NATIVE_MAIL_DELETE_INPUT")
        val payload=JSONObject().put("kind",kind).put("mailbox_id",mailbox)
            .put("current_password",password).put("totp_code",totp)
        if(message!=null)payload.put("message_id",message)
        return try{signedJsonMutation("/api/account/native-device/mail/delete",payload,device)}
        finally{payload.remove("current_password");payload.remove("totp_code")}
    }

    internal fun internalMail(op:String,payload:JSONObject,device:String,password:String="",totp:String=""):Response {
        if(op !in NativeAccountInternalProtocol.ops || currentId()!=device)
            return Response(401,null,"NATIVE_INTERNAL_DEVICE_OR_ROUTE")
        val body=if(op in NativeAccountInternalProtocol.writes){
            if(password.length>256||!totp.matches(Regex("^(?:[0-9]{6})?$"))||
                (password.isEmpty()&&totp.isEmpty()))return Response(400,null,"NATIVE_INTERNAL_STEP_UP")
            JSONObject().put("payload",payload).put("current_password",password).put("totp_code",totp)
        }else{
            if(password.isNotEmpty()||totp.isNotEmpty())return Response(400,null,"NATIVE_INTERNAL_READ_INPUT")
            payload
        }
        return try {
            val response=signedJsonMutation(NativeAccountInternalProtocol.prefix+op,body,device)
            if(currentId()!=device)Response(401,null,"NATIVE_INTERNAL_STATE_UNCONFIRMED")else response
        } finally { if(op in NativeAccountInternalProtocol.writes){body.remove("current_password");body.remove("totp_code")} }
    }

    private fun signedJsonMutation(path:String,payload:JSONObject,expectedDevice:String?=null):Response {
        check(Looper.myLooper()!=Looper.getMainLooper())
        val internalOp=NativeAccountInternalProtocol.operation(path)
        if(internalOp==null&&path !in setOf("/api/account/native-device/push/register","/api/account/native-device/push/revoke",
            "/api/account/native-device/transfers/create","/api/account/native-device/transfers/delete","/api/account/native-device/mail/delete","/api/account/native-device/mail-search"))return Response(400,null,"NATIVE_PATH_INVALID")
        if(internalOp!=null&&expectedDevice==null)return Response(401,null,"NATIVE_INTERNAL_DEVICE_REQUIRED")
        val id = currentId() ?: return Response(401, null, "NATIVE_DEVICE_NOT_PAIRED")
        if(expectedDevice!=null&&id!=expectedDevice)return Response(401,null,"NATIVE_DEVICE_CHANGED")
        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty() || bytes.size > (if(internalOp!=null)32768 else 4800)) { bytes.fill(0); return Response(400, null, "NATIVE_BODY_TOO_LARGE") }
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { b -> "%02x".format(b.toInt() and 0xff) }
        val stamp = System.currentTimeMillis()
        val n = nonce()
        val canonical = listOf(
            "orbit-native-request-v1", "POST", ORIGIN, path, digest, stamp.toString(), n
        ).joinToString("\n")
        var connection: HttpsURLConnection? = null
        return try {
            connection = URL(ORIGIN + path).openConnection() as HttpsURLConnection
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = "POST"
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.doOutput = true
            connection.setRequestProperty("Origin", ORIGIN)
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("X-Orbit-Device", id)
            connection.setRequestProperty("X-Orbit-Stamp", stamp.toString())
            connection.setRequestProperty("X-Orbit-Nonce", n)
            connection.setRequestProperty("X-Orbit-Signature", sign(canonical))
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream
                         else connection.errorStream
            val result = stream?.use { input ->
                val limit = if((internalOp!=null||path=="/api/account/native-device/mail-search")&&code in 200..299)256_000 else 8192
                val buffer = ByteArray(limit + 1)
                var count = 0
                while (count < buffer.size) {
                    val read = input.read(buffer, count, buffer.size - count)
                    if (read < 0) break
                    count += read
                }
                if (count > limit) throw IOException("Native push response too large")
                JSONObject(String(buffer, 0, count, Charsets.UTF_8))
            }
            Response(code, result, if (code in 200..299) null else result?.optString("error", "HTTP_$code"))
        } catch (_: Exception) {
            Response(503, null, if(internalOp!=null) "NATIVE_INTERNAL_STATE_UNCONFIRMED" else if(path.contains("/transfers/")) "NATIVE_TRANSFER_NETWORK_UNCONFIRMED" else if(path.endsWith("/mail/delete")) "NATIVE_MAIL_DELETE_UNCONFIRMED" else if(path.endsWith("/mail-search")) "NATIVE_SEARCH_NETWORK_UNAVAILABLE" else "NATIVE_PUSH_NETWORK_UNAVAILABLE")
        } finally {
            bytes.fill(0)
            connection?.disconnect()
        }
    }

    private fun perform(path: String, method: String, inboxSnapshot: String? = null): Response {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Native mail HTTP on UI thread" }
        if (!((method == "GET" && ENDPOINT.matches(path)) ||
            (method == "POST" && path == "/api/account/native-device/revoke-self")))
            return Response(400, null, "NATIVE_PATH_INVALID")
        val id = currentId() ?: return Response(401, null, "NATIVE_DEVICE_NOT_PAIRED")
        val stamp = System.currentTimeMillis()
        val n = nonce()
        val canonical = listOf(
            "orbit-native-request-v1", method, ORIGIN, path, EMPTY_SHA256,
            stamp.toString(), n
        ).joinToString("\n")
        var connection: HttpsURLConnection? = null
        return try {
            connection = URL(ORIGIN + path).openConnection() as HttpsURLConnection
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("X-Orbit-Device", id)
            connection.setRequestProperty("X-Orbit-Stamp", stamp.toString())
            connection.setRequestProperty("X-Orbit-Nonce", n)
            connection.setRequestProperty("X-Orbit-Signature", sign(canonical))
            // Transport validator only; signature and device authorization are unchanged.
            connection.useCaches = false
            if (method == "GET" && path.endsWith("/messages") &&
                inboxSnapshot != null && (inboxSnapshot == "full" ||
                    inboxSnapshot.matches(Regex("^[a-f0-9]{64}$")))) {
                connection.setRequestProperty("X-Orbit-Inbox-Snapshot", inboxSnapshot)
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                // Preserve status even when a proxy serves HTML rather than JSON.
                val error = try {
                    connection.errorStream?.use { input ->
                        val buffer = ByteArray(8193)
                        var count = 0
                        while (count < buffer.size) {
                            val n = input.read(buffer, count, buffer.size-count)
                            if (n < 0) break
                            count += n
                        }
                        if (count > 8192) null else JSONObject(String(buffer,0,count,Charsets.UTF_8))
                            .optString("error").takeIf { it.matches(Regex("^[A-Z0-9_]{1,80}$")) }
                    }
                } catch (_: Exception) { null }
                return Response(code, null, error ?: "HTTP_$code")
            }
            val stream = connection.inputStream
            // Only explicit signed QR-image reads may receive the larger bounded payload.
            val limit = if (path.endsWith("/qr-images")) 1100000 else if (Regex("/attachments/[A-Za-z0-9_-]{1,128}$").containsMatchIn(path)) 710000 else 65536
            val bytes = stream.use { input ->
                val buf = ByteArray(limit + 1)
                var count = 0
                while (count < buf.size) {
                    val read = input.read(buf, count, buf.size - count)
                    if (read < 0) break
                    count += read
                }
                if (count > limit) throw IOException("Native response too large")
                buf.copyOf(count)
            }
            Response(code, JSONObject(String(bytes, Charsets.UTF_8)))
        } catch (_: Exception) {
            Response(503, null, "NATIVE_NETWORK_UNAVAILABLE")
        } finally {
            connection?.disconnect()
        }
    }
}
