package de.kango99w.orbitadmin

import java.util.Locale
import java.text.Normalizer

/** Bounded, conservative local fallback. A candidate is never proof of sender trust. */
object MailCodeCandidate {
    private val digits = Regex("^[0-9]{4,8}$")
    private val serverCode = Regex("^[A-Za-z0-9-]{4,16}$")
    private val labelPattern = """(?:\b(?:verification|security|one[- ]time|authentication|login|confirmation)\s+(?:code|password)\b|\b(?:OTP|passcode)\b|驗證碼|验证码|校驗碼|校验码|動態碼|动态码|登入碼|登錄碼|登录码|確認碼|确认码|認證碼|认证码|驗證代碼|验证代码|認證代碼|认证代码|一次性(?:密碼|密码|代碼|代码)|一次性通行碼|一次性通行码|一次性安全碼|一次性安全码|一次性驗證代碼|安全碼|安全码|認証コード|確認コード|ワンタイムパスワード|인증\s*코드|인증번호|일회용\s*코드|보안\s*코드)"""
    // Only accept compact digits or explicit same-line six-digit groupings.
    // A grouped prefix must not turn a longer phone/account number into a code.
    private val codePattern = """(?:[0-9]{3}[ \t-][0-9]{3}|[0-9]{2}[ \t-][0-9]{2}[ \t-][0-9]{2}|[0-9](?:[ \t][0-9]){5}|[0-9]{4,8})(?![0-9A-Za-z-]|/[0-9]|[ \t-]+[0-9])"""
    private val labeled = Regex(labelPattern + """\s*(?:(?:is|are)\s+|(?:為|为|是|如下)\s*[:：=]?\s*|[:：=]\s*)?("""+codePattern+""")""", RegexOption.IGNORE_CASE)
    private val reverse = Regex("""(?<![0-9A-Za-z/-])("""+codePattern+""")[ \t]*(?:是|為|为)[ \t]*(?:您(?:的)?|你的)?[ \t]*"""+labelPattern, RegexOption.IGNORE_CASE)
    private val subjectLabelOnly = Regex("""^\s*(?:(?:您的|你的|Your)\s*)?"""+labelPattern+"""\s*[:：]?\s*$""", RegexOption.IGNORE_CASE)
    private val isolated = Regex("""^\s*("""+codePattern+""")\s*$""")
    private fun normalizeCode(raw:String):String? {
        val compact=raw.filter{it in '0'..'9'}
        if(!digits.matches(compact))return null
        if(Regex("^(?:19|20)[0-9]{2}$").matches(compact))return null
        if(compact.length==8){
            val year=compact.take(4).toInt()
            val month=compact.substring(4,6).toInt()
            val day=compact.takeLast(2).toInt()
            if(year in 1900..2099&&month in 1..12&&day in 1..31)return null
        }
        return compact
    }
    data class Candidate(val value: String, val local: Boolean)
    fun isTraditionalChinese(locale: Locale = Locale.getDefault()): Boolean {
        return locale.language.equals("zh", ignoreCase = true) &&
            (locale.script.equals("Hant", ignoreCase = true) ||
                locale.country.uppercase(Locale.ROOT) in setOf("TW", "HK", "MO"))
    }
    fun isEnglish(locale: Locale = Locale.getDefault()): Boolean =
        locale.language.equals("en", ignoreCase = true)
    fun label(candidate: Candidate, locale: Locale = Locale.getDefault()): String = when {
        isTraditionalChinese(locale) ->
            if (candidate.local) "本機辨識的候選驗證碼" else "郵件候選驗證碼"
        isEnglish(locale) ->
            if (candidate.local) "Locally detected code candidate" else "Email code candidate"
        else -> if (candidate.local) "本机识别的候选验证码" else "邮件候选验证码"
    }
    fun clipboardLabel(locale: Locale = Locale.getDefault()): String = when {
        isTraditionalChinese(locale) -> "驗證碼"
        isEnglish(locale) -> "Verification code"
        else -> "验证码"
    }
    fun copyAction(locale: Locale = Locale.getDefault()): String = when {
        isTraditionalChinese(locale) -> "複製"
        isEnglish(locale) -> "Copy"
        else -> "复制"
    }
    fun copiedNotice(locale: Locale = Locale.getDefault()): String = when {
        isTraditionalChinese(locale) -> "驗證碼已複製；請留意系統剪貼簿的隱私保護。"
        isEnglish(locale) -> "Code copied. Be mindful of clipboard privacy."
        else -> "验证码已复制；请注意系统剪贴板的隐私保护。"
    }
    private val ignoredTokens = Regex("""\b(?:https?://|www\.)[^\s<>"']+|\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""", RegexOption.IGNORE_CASE)
    private val invisible = Regex("[\u200B-\u200D\u2060\uFEFF]")
    private fun scanText(value: String, limit: Int): String =
        Normalizer.normalize(value.take(limit), Normalizer.Form.NFKC)
            .replace(invisible, "").replace(ignoredTokens, " ")
    fun find(server: String, subject: String, body: String): Candidate? {
        val provided = server.trim()
        if (serverCode.matches(provided)) return Candidate(provided, false)
        val title=scanText(subject,512)
        val content=scanText(body,16000)
        // Scan the fields separately so an unrelated body number cannot be
        // accidentally joined to a partial subject code.
        val codes=(sequenceOf(title,content).flatMap { field->
            labeled.findAll(field).map{it.groupValues[1]}+reverse.findAll(field).map{it.groupValues[1]}
        }+sequenceOf(if(subjectLabelOnly.matches(title))isolated.matchEntire(content)?.groupValues?.get(1) else null).filterNotNull())
            .mapNotNull(::normalizeCode).distinct().take(2).toList()
        return codes.singleOrNull()?.let { Candidate(it, true) }
    }
}
