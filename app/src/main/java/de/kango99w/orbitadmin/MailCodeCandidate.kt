package de.kango99w.orbitadmin

/** Bounded, conservative local fallback. A candidate is never proof of sender trust. */
object MailCodeCandidate {
    private val digits = Regex("^[0-9]{4,8}$")
    private val serverCode = Regex("^[A-Za-z0-9-]{4,16}$")
    private val labeled = Regex(
        """(?:\b(?:verification|security|one[- ]time|authentication)\s+(?:code|password)\b|\bOTP\b|验证码|驗證碼|校验码|認証コード)\s*(?:is\s+|[:：=]\s*)?([0-9]{4,8})(?![0-9A-Za-z-])""",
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
