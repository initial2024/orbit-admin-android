package de.kango99w.orbitadmin

import org.json.JSONArray
import java.net.URI
import java.util.Locale

/** Safe, bounded HTTPS links for the native reader; nothing is opened automatically. */
data class NativeSafeMailLink(val url: String, val host: String, val label: String)

object NativeMailLinks {
    /** A candidate verification action, not proof that the sending site is trustworthy. */
    fun priority(links: List<NativeSafeMailLink>): NativeSafeMailLink? {
        val actions=Regex("验证|驗證|确认|確認|激活|啟用|啟動|重置|登录|登入|verify|verification|confirm|activate|reset|sign.?in|log.?in|authorize|authentication",
            RegexOption.IGNORE_CASE)
        return links.mapNotNull { item ->
            val safe=approved(item.url) ?: return@mapNotNull null
            val path=try { URI(item.url).path.orEmpty() } catch(_: Exception) { "" }
            val score=(if(actions.containsMatchIn(item.label)) 100 else 0) +
                (if(actions.containsMatchIn(path)) 20 else 0)
            if(score==0) null else safe.copy(label=item.label.take(120)) to score
        }.maxByOrNull { it.second }?.first
    }

    private val naked = Regex("""https://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val ipv4 = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
    private val hostName = Regex("""^[a-z0-9.-]+$""")
    // Attribute values are HTML, not URL-encoded strings. Decode only the HTML separator.
    private val ampEntity = Regex("""&(?:amp|#38|#x26);""", RegexOption.IGNORE_CASE)
    private val anchor = Regex("""<a\b([^>]*?)(?:>([\s\S]*?)</a\s*>|>)""", RegexOption.IGNORE_CASE)
    private val href = Regex("""(?:^|\s)href\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
    private fun htmlUrl(value: String): String = ampEntity.replace(value, "&")
    private val trailing = ".,;:!?)。 ，；：！？"

    fun approved(url: String): NativeSafeMailLink? {
        if (url.isBlank() || url.length > 2048 ||
            url.any { it.isISOControl() || it.isWhitespace() || it == '\\' }) return null
        return try {
            val uri = URI(url)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            if (uri.scheme?.lowercase(Locale.ROOT) != "https" || uri.userInfo != null ||
                (uri.rawFragment?.length ?: 0) > 512 ||
                uri.port !in listOf(-1, 443) ||
                host.length !in 4..253 || !hostName.matches(host) ||
                host == "localhost" || host.endsWith(".localhost") ||
                host.endsWith(".local") || host.endsWith(".internal") ||
                !host.contains('.') || host.startsWith('.') || host.endsWith('.') ||
                ipv4.matches(host) || host.substringAfterLast('.').none { it in 'a'..'z' } ||
                host.split('.').any { it.isBlank() || it.length > 63 ||
                    it.startsWith('-') || it.endsWith('-') } ||
                host.split('.').all { it.matches(Regex("^(?:[0-9]+|0x[0-9a-f]+)$")) })
                null
            else NativeSafeMailLink(url, host, host)
        } catch (_: Exception) { null }
    }

    fun read(value: JSONArray?, text: String, html: String): List<NativeSafeMailLink> {
        val result = LinkedHashMap<String,NativeSafeMailLink>()
        fun add(candidate: String, label: String = "") {
            if (result.size >= 12) return
            val safe = approved(candidate) ?: return
            val display = label.trim().replace(Regex("""\s+""")," ").take(120)
            result.putIfAbsent(safe.url, safe.copy(label = display.ifBlank { safe.host }))
        }
        if (value != null) for (i in 0 until minOf(value.length(),24)) {
            val link = value.optJSONObject(i) ?: continue
            add(link.optString("url"),link.optString("label"))
        }
        // Inert anchor extraction for older servers. Never render HTML or load remote resources.
        if (result.size < 12) {
            val boundedHtml = html.take(16000).replace(Regex("""<!--[\s\S]*?(?:-->|$)|<(script|style)\b[^>]*>[\s\S]*?</\1\s*>""",RegexOption.IGNORE_CASE)," ")
            for (match in anchor.findAll(boundedHtml)) {
                val attribute = href.find(match.groupValues[1]) ?: continue
                val raw = attribute.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: continue
                add(htmlUrl(raw), match.groupValues[2].replace(Regex("""<[^>]*>"""), " "))
                if (result.size >= 12) break
            }
        }
        // Plain text is not MIME wire data. Do not URL-decode or sort parameters.
        if (result.size < 12) {
            val visibleHtml = html.take(16000).replace(Regex("""<!--[\s\S]*?(?:-->|$)|<(script|style)\b[^>]*>[\s\S]*?</\1\s*>""",RegexOption.IGNORE_CASE)," ").replace(Regex("""<[^>]*>""")," ")
            for (match in naked.findAll((text.take(16000)+"\n"+visibleHtml).take(32000))) {
                // Keep legal ASCII punctuation in signed query/fragment values.
                val raw=match.value
                add(if(raw.contains('?')||raw.contains('#'))raw.trimEnd { it in "。，；：！？）" }
                    else raw.trimEnd { it in trailing })
                if (result.size >= 12) break
            }
        }
        return result.values.toList()
    }
}
