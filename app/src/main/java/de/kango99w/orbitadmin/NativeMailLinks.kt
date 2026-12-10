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
        val optOut=Regex("unsubscribe|opt[-_ ]?out|退订|退訂|取消订阅|取消訂閱|取消关注|取消關注",RegexOption.IGNORE_CASE)
        return links.mapNotNull { item ->
            val safe=approved(item.url) ?: return@mapNotNull null
            val path=try { URI(item.url).path.orEmpty() } catch(_: Exception) { "" }
            if(optOut.containsMatchIn(item.label)||optOut.containsMatchIn(path))return@mapNotNull null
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
    // Tokenize complete tags, including quoted '>' and '<a ...>' inside attributes.
    // No HTML rendering, script evaluation, or resource loading.
    private val tag = Regex("""<!--[\s\S]*?(?:-->|$)|<(/?)([a-z][a-z0-9:-]*)(?=\s|/?>)((?:[^<>"']|"[^"]*"|'[^']*')*)>""", RegexOption.IGNORE_CASE)
    private val attr = Regex("""([^\s"'<>/=]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>]+)))?""")
    private val inertTags=setOf("script","style","template","textarea","title","noscript")
    private data class HtmlLinks(val links:List<Pair<String,String>>,val visible:String)
    private fun parseHtml(input:String):HtmlLinks {
        val html=input.take(16000)
        val links=mutableListOf<Pair<String,String>>()
        val visible=StringBuilder()
        var inert:String?=null
        var inertDepth=0
        var current:String?=null
        val label=StringBuilder()
        var cursor=0
        fun appendText(value:String){
            if(inert!=null)return
            visible.append(value)
            if(current!=null&&label.length<240)label.append(value.take(240-label.length))
        }
        fun finish(){
            current?.let{if(links.size<64)links.add(it to label.toString())}
            current=null;label.clear()
        }
        for(t in tag.findAll(html)){
            appendText(html.substring(cursor,t.range.first))
            cursor=t.range.last+1
            val name=t.groupValues[2].lowercase(Locale.ROOT)
            if(name.isEmpty())continue
            val closing=t.groupValues[1]=="/"
            if(inert!=null){
                if(name==inert){
                    if(closing){inertDepth--;if(inertDepth<=0)inert=null}
                    else if(name=="template")inertDepth++
                }
                continue
            }
            if(!closing&&name in inertTags){inert=name;inertDepth=1;continue}
            if(name=="a"){
                finish()
                if(!closing){
                    val candidates=attr.findAll(t.groupValues[3])
                        .filter{it.groupValues[1].equals("href",true)}.toList()
                    if(candidates.size==1){
                        val raw=candidates.single().groupValues.drop(2).firstOrNull{it.isNotEmpty()}
                        if(raw!=null)current=htmlUrl(raw)
                    }
                }
            }else appendText(" ")
        }
        appendText(html.substring(cursor))
        finish()
        return HtmlLinks(links,visible.toString())
    }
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
            val safe = approved(candidate) ?: return
            if (result.size >= 96 && safe.url !in result) return
            val display = label.trim().replace(Regex("""\s+""")," ").take(120)
            val existing=result[safe.url]
            if(existing==null||(existing.label==existing.host&&display.isNotBlank()))
                result[safe.url]=safe.copy(label=display.ifBlank{safe.host})
        }
        if (value != null) for (i in 0 until minOf(value.length(),32)) {
            val link = value.optJSONObject(i) ?: continue
            add(link.optString("url"),link.optString("label"))
        }
        // Parse inert, bounded HTML once; never interpret strings in other attributes as anchors.
        val parsed=parseHtml(html)
        for((url,label) in parsed.links)add(url,label)
        // Plain text is not MIME wire data. Do not URL-decode or sort parameters.
        if (result.size < 96) {
            val visibleHtml=parsed.visible
            for (match in naked.findAll((text.take(16000)+"\n"+visibleHtml).take(32000))) {
                // Keep legal ASCII punctuation in signed query/fragment values.
                val raw=match.value
                add(if(raw.contains('?')||raw.contains('#'))raw.trimEnd { it in "。，；：！？）" }
                    else raw.trimEnd { it in trailing })
                if (result.size >= 96) break
            }
        }
        val all=result.values.toList()
        val first=all.take(12)
        val preferred=priority(all)
        return if(preferred!=null&&first.none{it.url==preferred.url}) listOf(preferred)+first.take(11) else first
    }
}
