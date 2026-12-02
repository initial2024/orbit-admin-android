package de.kango99w.orbitadmin

import org.json.JSONObject
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class PrivateQuotaWindow(val used:Long,val limit:Long?,val sent:Long?,val received:Long?,val reset:String)
internal data class PrivateQuota(val checked:Long,val daily:PrivateQuotaWindow,val monthly:PrivateQuotaWindow,val observed:Boolean=false,val scheduledMonthly:Long=0) {
    fun freshUntil():Long = minOf(checked+600000L,java.time.Instant.parse(daily.reset).toEpochMilli(),java.time.Instant.parse(monthly.reset).toEpochMilli())
    fun isFresh(now:Long=System.currentTimeMillis()):Boolean = checked<=now+120000L && now<freshUntil()
    companion object {
        fun parse(value:JSONObject?,now:Long=System.currentTimeMillis()):PrivateQuota? {
            if(value==null || (value.opt("v") as? Number)?.toDouble()!=1.0)return null
            val observed=value.opt("scope")=="orbit_observed"
            if(!observed && value.opt("scope")!="resend_account")return null
            if(observed && (value.opt("provider_quota_verified")!=false || value.opt("partial")!=true ||
                value.opt("counting_basis")!="accepted_recipient_units"))return null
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
                val sent=if(observed)null else (number(obj.opt("sent"))?:return null)
                val received=if(observed)null else (number(obj.opt("received"))?:return null)
                if(!observed && ((sent?:return null)+(received?:return null)!=used))return null
                val unlimited=obj.isNull("limit")
                val limit=if(unlimited)null else number(obj.opt("limit"))?:return null
                if(unlimited && !obj.isNull("remaining"))return null
                if(!unlimited && number(obj.opt("remaining"))!=maxOf(0L,limit!!-used))return null
                val reset=obj.opt("resets_at") as? String ?: return null
                val until=try{java.time.Instant.parse(reset).toEpochMilli()}catch(_:Exception){return null}
                if(until<=checked)return null
                return PrivateQuotaWindow(used,limit,sent,received,reset)
            }
            val daily=window(value.optJSONObject("daily"))?:return null
            val monthly=window(value.optJSONObject("monthly"))?:return null
            val scheduled=if(observed)(number(value.opt("scheduled_monthly"))?:return null) else 0L
            if(observed&&(daily.used>monthly.used||scheduled>monthly.used))return null
            return PrivateQuota(checked,daily,monthly,observed,scheduled).takeIf{it.isFresh(now)}
        }
    }
}

@Composable
internal fun PrivateQuotaCard(owner:String,refreshKey:String,client:NativePrivateMailClient,
    stillAuthorized:()->Boolean,sendBusy:Boolean) {
    var expanded by remember(owner){mutableStateOf(true)}
    var revision by remember(owner){mutableIntStateOf(0)}
    var loading by remember(owner){mutableStateOf(false)}
    var data by remember(owner){mutableStateOf<PrivateQuota?>(null)}
    var notice by remember(owner){mutableStateOf("展开查看真实日/月额度")}
    LaunchedEffect(owner,refreshKey,revision,expanded,sendBusy) {
        if(!expanded||sendBusy||!stillAuthorized()){data=null;loading=false;notice=if(sendBusy)"提交完成后重新核对额度" else "展开或刷新以查看额度";return@LaunchedEffect}
        data=null
        loading=true
        val epoch=client.epoch()
        val reply=withContext(Dispatchers.IO){client.usage(epoch)}
        if(!stillAuthorized()||epoch!=client.epoch()){data=null;loading=false;notice="会话已变化，请重新核验额度";return@LaunchedEffect}
        data=if(reply.status==200)PrivateQuota.parse(reply.value) else null
        notice=when{
            data!=null -> ""
            reply.status==401 -> "发信会话未验证，请重新连接"
            reply.status==429 -> "查询过于频繁，请稍后刷新"
            else -> "额度数据暂不可用，不代表额度为零"
        }
        loading=false
    }
    LaunchedEffect(data,expanded,sendBusy) {
        val snapshot=data?:return@LaunchedEffect
        if(!expanded||sendBusy)return@LaunchedEffect
        // Do not keep a verified label across a provider reset or after ten minutes.
        while(snapshot.isFresh()&&stillAuthorized())delay(minOf(1000L,(snapshot.freshUntil()-System.currentTimeMillis()).coerceAtLeast(1L)))
        if(data===snapshot){data=null;notice="额度快照已过期或会话已变化，请刷新。"}
    }
    val visibleData=data?.takeIf{it.isFresh()&&!sendBusy&&stillAuthorized()}
    Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        color=MaterialTheme.colorScheme.secondaryContainer.copy(alpha=.5f),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("发信额度 · Resend",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起" else "查看")}
            }
            if(expanded) {
                if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                visibleData?.let{q->
                    Text(if(q.observed)"Orbit 本服务统计 · 非官方余额" else "Resend 官方已核验",style=MaterialTheme.typography.labelLarge)
                    val unknown=if(q.observed)"上限未配置" else "不限额"
                    listOf("今日" to q.daily,"本月" to q.monthly).forEach{(label,w)->
                        Text("$label：${w.used} / ${w.limit?.toString()?:unknown}",style=MaterialTheme.typography.titleSmall)
                        if(w.limit!=null && w.limit>0)LinearProgressIndicator(progress={(w.used.toFloat()/w.limit.toFloat()).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                        val remaining=w.limit?.let{maxOf(0L,it-w.used).toString()}?:unknown
                        Text(if(q.observed)"已接受收件人计数 ${w.used} · 配置内余量估算 $remaining"
                            else "已发 ${w.sent} · 已收 ${w.received} · 剩余 $remaining",style=MaterialTheme.typography.bodySmall)
                        Text("重置：${w.reset}",style=MaterialTheme.typography.labelSmall)
                    }
                    if(q.observed)Text("含定时接受 ${q.scheduledMonthly}；不含外部应用及启用前用量，不能作为真实余额。",style=MaterialTheme.typography.bodySmall)
                    Text("查询时间："+java.time.Instant.ofEpochMilli(q.checked).toString(),style=MaterialTheme.typography.labelSmall)
                }
                if(notice.isNotBlank()&&!loading)Text(notice,style=MaterialTheme.typography.bodySmall)
                if(visibleData!=null&&visibleData.observed!=true)Text("服务商账户共享额度（收发合计），不是单个发件地址额度。",style=MaterialTheme.typography.labelSmall)
                TextButton(enabled=!loading&&!sendBusy,onClick={revision++}){Text("刷新额度")}
            } else Text("查看日/月用量与来源",style=MaterialTheme.typography.labelSmall)
        }
    }
}
