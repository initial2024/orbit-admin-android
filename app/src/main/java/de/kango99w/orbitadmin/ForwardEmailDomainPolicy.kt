package de.kango99w.orbitadmin

import java.util.Locale
import org.json.JSONObject

/** Only a server-authenticated webhook can activate a managed domain. */
internal object ForwardEmailDomainPolicy {
    fun normalize(raw: String): String? {
        val d=raw.trim().lowercase(Locale.ROOT)
        if(d.length !in 3..253 || d.endsWith(".localhost")) return null
        val parts=d.split('.')
        if(parts.size<2 || parts.any{it.length !in 1..63 ||
                !it.matches(Regex("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"))} ||
            !parts.last().matches(Regex("[a-z]{2,63}"))) return null
        return d
    }
    data class State(val domain:String,val state:String,val probe:String?,val managed:Boolean=false)
    fun permitted(action:String,state:State?,owns:Boolean):Boolean = when(action) {
        "register" -> owns && state?.state=="absent"
        "disable" -> state?.managed==true && state.state in setOf("active","pending")
        "reenable" -> owns && state?.managed==true && state.state=="disabled"
        else -> false
    }
    fun lookup(body:JSONObject?,domain:String):State? {
        val requests=body?.optJSONArray("domain_requests") ?: return null
        for(i in 0 until requests.length()) {
            val row=requests.optJSONObject(i) ?: continue
            if(row.optString("domain")!=domain || row.optString("ingress")!="forwardemail_webhook") continue
            val state=row.optString("state")
            if(state !in setOf("pending","active","disabled")) return null
            val address=row.optString("verification_address","")
            val probe=address.takeIf{state=="pending" && it.endsWith("@"+domain) &&
                it.substringBefore('@').matches(Regex("v-[0-9a-f]{24}"))}
            return State(domain,state,probe,true)
        }
        val domains=body.optJSONArray("admin_domains") ?: return null
        for(i in 0 until domains.length()) {
            val row=domains.optJSONObject(i) ?: continue
            if(row.optString("domain")==domain && row.optBoolean("enabled",false) &&
                row.optBoolean("admin_only",false)) return State(domain,"active",null)
        }
        return State(domain,"absent",null)
    }
}
