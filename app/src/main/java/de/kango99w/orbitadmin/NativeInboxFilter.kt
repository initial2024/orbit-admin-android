package de.kango99w.orbitadmin

import java.text.Normalizer
import java.util.Locale

/** Local metadata filtering, never an authorization check or proof of sender trust. */
object NativeInboxFilter {
    private val codeSubject = Regex(
        """(?:驗證碼|验证码|校驗碼|校验码|認證碼|认证码|驗證代碼|验证代码|動態碼|动态码|登入碼|登录码|安全碼|安全码|一次性(?:密碼|密码|代碼|代码)|認証コード|確認コード|ワンタイムパスワード|인증\s*코드|인증번호|일회용\s*코드|\bOTP\b|\b(?:verification|security|login|authentication|confirmation|one[- ]time)\s+(?:code|password)\b)""", RegexOption.IGNORE_CASE)
    private fun normalize(value: String): String =
        Normalizer.normalize(value.take(512), Normalizer.Form.NFKC).lowercase(Locale.ROOT)

    fun matches(sender: String, subject: String, query: String, codesOnly: Boolean): Boolean {
        val normalizedSubject = normalize(subject)
        val needle = normalize(query).trim()
        val matchesQuery = when {
            needle.startsWith("from:") -> normalize(sender).contains(needle.removePrefix("from:").trim())
            needle.startsWith("subject:") -> normalizedSubject.contains(needle.removePrefix("subject:").trim())
            else -> needle.isEmpty() || normalizedSubject.contains(needle) || normalize(sender).contains(needle)
        }
        return (!codesOnly || codeSubject.containsMatchIn(normalizedSubject)) && matchesQuery
    }
}
