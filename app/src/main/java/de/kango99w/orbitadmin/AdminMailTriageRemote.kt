package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject

internal data class RemoteMailTriage(val revision:Long,val rules:AdminMailTriage)

internal object AdminMailTriageRemote {
    const val PATH="/api/admin/mail-triage"
    fun parse(reply:NativeAdminClient.Reply,owner:String):RemoteMailTriage? {
        if(reply.status!=200)return null
        val obj=reply.value?:return null
        if(obj.opt("owner")!=owner)return null
        val raw=obj.opt("revision") as? Number?:return null
        val revision=raw.toLong()
        if(revision<0||revision>=9007199254740991L||raw.toDouble()!=revision.toDouble())return null
        return try {
            fun read(key:String,max:Int):Set<String>{
                val a=obj.getJSONArray(key);require(a.length()<=max)
                val v=(0 until a.length()).map{a.opt(it) as? String?:throw IllegalArgumentException("invalid rule")}
                require(v.size==v.toSet().size);return v.toSet()
            }
            val rules=AdminMailTriage(read("spam",500),read("blocked",200))
            if(!rules.valid()||(revision==0L&&rules!=AdminMailTriage()))null else RemoteMailTriage(revision,rules)
        }catch(_:Exception){null}
    }
    fun payload(owner:String,revision:Long,rules:AdminMailTriage):JSONObject{
        require(PrivateMailDraftStore.validOwner(owner)&&revision in 0 until 9007199254740990L&&rules.valid())
        return JSONObject().put("expected_owner",owner).put("revision",revision)
            .put("spam",JSONArray(rules.spam.sorted())).put("blocked",JSONArray(rules.blocked.sorted()))
    }
}
