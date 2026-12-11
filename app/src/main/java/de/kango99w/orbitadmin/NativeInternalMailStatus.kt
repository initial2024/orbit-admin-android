package de.kango99w.orbitadmin

import org.json.JSONObject

/** The write flag describes server availability. Each mutation still requires account verification. */
internal data class NativeInternalMailStatus(
    val mailboxCount:Int,val dailyUsed:Int,val baseDailyLimit:Int,
    val retentionDays:Int,val discoveryEnabled:Boolean,val observedAt:Long,val resetAt:Long,val writesEnabled:Boolean
) {
    companion object {
        private fun integer(o:JSONObject,key:String,max:Long):Long? {
            val n=(o.opt(key) as? Number)?.toDouble() ?: return null
            return n.takeIf { it.isFinite() && it>=0 && it<=max.toDouble() && it%1.0==0.0 }?.toLong()
        }
        fun parse(o:JSONObject?):NativeInternalMailStatus? {
            if(o==null || o.opt("kind")!="orbit_native_internal_status" ||
                integer(o,"schema",1)!=1L || o.opt("read_only")!=true ||
                o.opt("effective_limit_verified")!=false || integer(o,"resend_used",0)!=0L) return null
            val count=integer(o,"mailbox_count",100000)?.toInt() ?: return null
            val used=integer(o,"daily_used",100000)?.toInt() ?: return null
            val limit=integer(o,"base_daily_limit",10)?.takeIf { it==10L }?.toInt() ?: return null
            val ttl=integer(o,"retention_days",3)?.takeIf { it==3L }?.toInt() ?: return null
            val enabled=o.opt("discovery_enabled") as? Boolean ?: return null
            val observed=integer(o,"observed_at",4102444800000L)?.takeIf { it>=946684800000L } ?: return null
            val reset=integer(o,"reset_at",4102444800000L) ?: return null
            if(reset!=(observed/86400000L+1)*86400000L) return null
            val writesEnabled=if(o.has("writes_enabled")) {
                o.opt("writes_enabled") as? Boolean ?: return null
            } else false
            return NativeInternalMailStatus(count,used,limit,ttl,enabled,observed,reset,writesEnabled)
        }
    }
}
