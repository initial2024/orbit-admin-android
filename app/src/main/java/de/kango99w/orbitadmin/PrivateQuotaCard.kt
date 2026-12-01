package de.kango99w.orbitadmin

import org.json.JSONObject
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class PrivateQuotaWindow(val used:Long,val limit:Long?,val sent:Long,val received:Long,val reset:String)
internal data class PrivateQuota(val checked:Long,val daily:PrivateQuotaWindow,val monthly:PrivateQuotaWindow) {
    companion object {
        fun parse(value:JSONObject?,now:Long=System.currentTimeMillis()):PrivateQuota? {
            if(value==null || (value.opt("v") as? Number)?.toDouble()!=1.0 || value.opt("scope")!="resend_account")return null
            fun number(v:Any?):Long? {
                val n=v as? Number ?: return null
                val l=n.toLong()
                return l.takeIf { it in 0..9_000_000_000_000L && n.toDouble()==l.toDouble() }
            }
            val checked=number(value.opt("checked_at")) ?: return null
            if(checked<=0 || checked>now+120000 || now-checked>600000)return null
            fun window(obj:JSONObject?):PrivateQuotaWindow? {
                if(obj==null||!obj.has("limit")||!obj.has("remaining"))return null
                val used=number(obj.opt("used"))?:return null
                val sent=number(obj.opt("sent"))?:return null
                val received=number(obj.opt("received"))?:return null
                if(sent+received!=used)return null
                val unlimited=obj.isNull("limit")
                val limit=if(unlimited)null else number(obj.opt("limit"))?:return null
                if(unlimited && !obj.isNull("remaining"))return null
                if(!unlimited && number(obj.opt("remaining"))!=maxOf(0L,limit!!-used))return null
                val reset=obj.opt("resets_at") as? String ?: return null
                val until=try{java.time.Instant.parse(reset).toEpochMilli()}catch(_:Exception){return null}
                if(until<=checked)return null
                return PrivateQuotaWindow(used,limit,sent,received,reset)
            }
            return PrivateQuota(checked,window(value.optJSONObject("daily"))?:return null,
                window(value.optJSONObject("monthly"))?:return null)
        }
    }
}

@Composable
internal fun PrivateQuotaCard(owner:String,refreshKey:String,client:NativePrivateMailClient,
    stillAuthorized:()->Boolean,sendBusy:Boolean) {
    var expanded by remember(owner){mutableStateOf(false)}
    var revision by remember(owner){mutableIntStateOf(0)}
    var loading by remember(owner){mutableStateOf(false)}
    var data by remember(owner){mutableStateOf<PrivateQuota?>(null)}
    var notice by remember(owner){mutableStateOf("展开查看真实日/月额度")}
    LaunchedEffect(owner,refreshKey,revision,expanded,sendBusy) {
        if(!expanded||sendBusy||!stillAuthorized()){loading=false;return@LaunchedEffect}
        data=null
        loading=true
        val epoch=client.epoch()
        val reply=withContext(Dispatchers.IO){client.usage(epoch)}
        if(!stillAuthorized()||epoch!=client.epoch())return@LaunchedEffect
        data=if(reply.status==200)PrivateQuota.parse(reply.value) else null
        notice=when{
            data!=null -> ""
            reply.status==401 -> "发信会话未验证，请重新连接"
            reply.status==429 -> "查询过于频繁，请稍后刷新"
            else -> "真实额度暂不可用，不代表额度为零"
        }
        loading=false
    }
    Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        color=MaterialTheme.colorScheme.secondaryContainer.copy(alpha=.5f),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("发信额度 · Resend",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起" else "查看")}
            }
            if(expanded) {
                if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                data?.let{q->
                    listOf("今日" to q.daily,"本月" to q.monthly).forEach{(label,w)->
                        Text("$label：${w.used} / ${w.limit?.toString()?:"不限额"}",style=MaterialTheme.typography.titleSmall)
                        if(w.limit!=null && w.limit>0)LinearProgressIndicator(progress={(w.used.toFloat()/w.limit.toFloat()).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                        Text("已发 ${w.sent} · 已收 ${w.received} · 剩余 ${w.limit?.let{maxOf(0L,it-w.used).toString()}?:"不限额"}",style=MaterialTheme.typography.bodySmall)
                        Text("重置：${w.reset}",style=MaterialTheme.typography.labelSmall)
                    }
                    Text("查询时间："+java.time.Instant.ofEpochMilli(q.checked).toString(),style=MaterialTheme.typography.labelSmall)
                }
                if(notice.isNotBlank()&&!loading)Text(notice,style=MaterialTheme.typography.bodySmall)
                Text("服务商账户共享额度（收发合计），不是单个发件地址额度。",style=MaterialTheme.typography.labelSmall)
                TextButton(enabled=!loading&&!sendBusy,onClick={revision++}){Text("刷新额度")}
            } else Text("查询服务商实际日/月用量",style=MaterialTheme.typography.labelSmall)
        }
    }
}
