package de.kango99w.orbitadmin

/** Bounded, conservative local fallback. A candidate is never proof of sender trust. */
object MailCodeCandidate {
    private val digits = Regex("^[0-9]{4,8}$")
    private val serverCode = Regex("^[A-Za-z0-9-]{4,16}$")
    private val labeled = Regex(
        """(?:\b(?:verification|security|one[- ]time|authentication)\s+(?:code|password)\b|\bOTP\b|(?:登入|登錄|登录|登陆)?(?:一次性|動態|动态|簡訊|短信|安全|帳戶|账号|帳號)?(?:驗證碼|验证码|认证码|認證碼|驗證代碼|验证代码|認證代碼|认证代码)|(?:一次性|動態|动态)?(?:密碼|密码)|安全碼|安全码|認証コード|確認コード|ワンタイムパスワード|인증\\s*코드|인증번호|일회용\\s*코드|보안\\s*코드)\s*(?:(?:is|are)\s+|(?:為|为|是|如下)\s*[:：=]?\s*|[:：=]\s*)?([0-9]{4,8})(?![0-9A-Za-z-])""",
        RegexOption.IGNORE_CASE)
    data class Candidate(val value: String, val local: Boolean)
    fun find(server: String, subject: String, body: String): Candidate? {
        val provided = server.trim()
        if (serverCode.matches(provided)) return Candidate(provided, false)
        val codes = labeled.findAll(subject.take(512) + "\n" + body.take(16000))
            .map { it.groupValues[1] }.filter { digits.matches(it) }.distinct().take(2).toList()
        return codes.singleOrNull()?.let { Candidate(it, true) }
    }
}
