package de.kango99w.orbitadmin

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.os.SystemClock
import androidx.core.os.BundleCompat
import java.text.Normalizer

internal object MobileMoeAssistant {
    private const val PACKAGE = "app.mobilemoe.chat"
    private const val CERT = "c70d71c292cc9adb8eb59d315adcf969a0e5922e6cd7acf561916f0cacc44f7d"
    private const val ACTION = "app.mobilemoe.chat.ORBIT_ASSIST_V1"
    private const val BROKER = "orbit.broker"
    private const val RESPONSE = "orbit.response"
    private const val MODE = "orbit.mode"
    private const val TEXT = "orbit.text"
    const val ALIAS = "orbit.alias"
    const val SUMMARY_MODE = "summary"
    const val ALIAS_MODE = "alias"
    private const val MAX_TEXT = 2400
    private const val PULL = 1
    private const val CONTENT = 2
    private const val TTL_MS = 18_000L

    private val sensitive = Regex(
        "验证码|驗證碼|动态码|動態碼|登录码|登入碼|安全码|安全碼|口令|一次性|密码|密碼|" +
            "パスワード|認証コード|인증\\s*코드|" +
            "\\b(?:otp|totp|passcode|password|api[ -]?key|bearer|recovery[ -]?code|verification[ -]?code|" +
            "login[ -]?code|security[ -]?code|confirm[ -]?your[ -]?account|one[ -]?time)\\b",
        RegexOption.IGNORE_CASE
    )
    private val links = Regex("""(?i)(?:https?://|www\.)[^\s<>"']+""")
    private val invisibles = Regex("[\u200B-\u200D\u2060\uFEFF]")
    private val codeOnly = Regex("[0-9][0-9 -]{2,12}[0-9]")

    fun summaryInput(detail: NativeMailDetail): String? {
        val body = detail.textBody.trim()
        if (body.isEmpty() || codeOnly.matches(body) || detail.possibleCode.isNotBlank()) return null
        val fields = listOf(detail.subject, body)
        val scan = fields.joinToString("\n") { Normalizer.normalize(it, Normalizer.Form.NFKC).replace(invisibles, "") }
        if (sensitive.containsMatchIn(scan) || MailCodeCandidate.find("", detail.subject, body) != null) return null
        val cleaned = links.replace("主题：${detail.subject.take(260)}\n正文：$body", "[链接已省略]")
        return cleaned.take(MAX_TEXT).trimEnd { it.isHighSurrogate() }
    }

    fun validAlias(value: String?): String? =
        value?.takeIf { it.matches(Regex("[a-z0-9](?:[a-z0-9-]{1,22}[a-z0-9])")) }

    /** A verified explicit activity receives a single-use Binder capability, never an email Intent extra. */
    fun request(context: Context, mode: String, text: String): Intent? {
        if (mode != SUMMARY_MODE && mode != ALIAS_MODE || text.isBlank() || text.length > MAX_TEXT) return null
        if (!context.packageManager.hasSigningCertificate(PACKAGE, CERT.chunked(2).map {
                it.toInt(16).toByte()
            }.toByteArray(), PackageManager.CERT_INPUT_SHA256)
        ) return null
        val handler = Handler(Looper.getMainLooper())
        val expires = SystemClock.elapsedRealtime() + TTL_MS
        var pending: String? = text
        val broker = object : ResultReceiver(handler) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (resultCode != PULL || resultData == null || SystemClock.elapsedRealtime() >= expires) return
                val reply = BundleCompat.getParcelable(resultData, RESPONSE, ResultReceiver::class.java) ?: return
                val payload = pending ?: return
                pending = null
                reply.send(CONTENT, Bundle().apply {
                    putString(MODE, mode)
                    putString(TEXT, payload)
                })
            }
        }
        handler.postDelayed({ pending = null }, TTL_MS)
        return Intent(ACTION).setComponent(ComponentName(PACKAGE, "$PACKAGE.orbit.OrbitAssistActivity"))
            .putExtra(BROKER, broker)
    }
}
