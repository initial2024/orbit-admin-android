package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class AdminVerificationItem(val realm:String,val id:String,val mailboxId:String,
    val address:String,val sender:String,val subject:String,val code:String,val time:Long) {
    val key get() = "$realm:$mailboxId:$id"
}
internal data class AdminVerificationFeed(val rows:List<AdminVerificationItem>,val scanned:Int,val unavailable:Int) {
    companion object {
        private val safeId=Regex("^[a-zA-Z0-9-]{8,64}$")
        fun parse(value:JSONObject?):AdminVerificationFeed? {
            if(value==null || value.optInt("window_hours")!=24 || value.optInt("scan_limit_per_realm")!=30)return null
            val items=value.optJSONArray("items")?:return null
            val scanned=value.optInt("scanned",-1)
            val unavailable=value.optInt("unavailable",-1)
            if(scanned !in 0..60 || unavailable !in 0..scanned || items.length()>scanned-unavailable)return null
            val rows=mutableListOf<AdminVerificationItem>()
            val keys=mutableSetOf<String>()
            for(i in 0 until items.length()) {
                val item=items.optJSONObject(i)?:return null
                val realm=item.optString("realm")
                val id=item.optString("id")
                val mailbox=item.optString("mailbox_id")
                val code=item.optString("code")
                if(realm !in setOf("ordinary","private") || !safeId.matches(id)||!safeId.matches(mailbox)||
                    MailCodeCandidate.find(code,"","")==null)return null
                val row=AdminVerificationItem(realm,id,mailbox,item.optString("mailbox_address").take(254),
                    item.optString("sender").take(240),item.optString("subject").take(240),code,item.optLong("received_at"))
                if(!keys.add(row.key))return null
                rows.add(row)
            }
            return AdminVerificationFeed(rows,scanned,unavailable)
        }
    }
}

@Composable
internal fun AdminVerificationCenterDialog(
    load:()->NativeAdminClient.Reply,
    stillAuthorized:()->Boolean,
    onUnauthorized:()->Unit,
    onDismiss:()->Unit,
    onCopy:(String)->Unit,
    formatTime:(Long)->String
) {
    var refresh by remember { mutableIntStateOf(0) }
    var feed by remember { mutableStateOf<AdminVerificationFeed?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var realm by remember { mutableStateOf("all") }
    LaunchedEffect(refresh) {
        loading=true;feed=null;error=""
        val response=withContext(Dispatchers.IO) { load() }
        if(!stillAuthorized()){onDismiss();return@LaunchedEffect}
        if(response.status in listOf(401,403,423)){onUnauthorized();return@LaunchedEffect}
        feed=if(response.status==200) AdminVerificationFeed.parse(response.value) else null
        if(feed==null)error="验证码中心暂不可用（HTTP ${response.status}），未显示旧结果。"
        loading=false
    }
    AlertDialog(onDismissRequest=onDismiss,
        title={Text("验证码中心",style=MaterialTheme.typography.titleLarge)},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("最近 24 小时 · 每类邮箱最多扫描 30 封邮件 · 候选码不代表发件人可信。",style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("all" to "全部","private" to "固定","ordinary" to "临时").forEach { (key,label)->
                        FilterChip(selected=realm==key,onClick={realm=key},label={Text(label)})
                    }
                }
                if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
                val snapshot=feed
                if(snapshot!=null){
                    Text("已扫描 ${snapshot.scanned} 封"+if(snapshot.unavailable>0)" · ${snapshot.unavailable} 封读取失败" else "",
                        style=MaterialTheme.typography.labelSmall)
                    val rows=snapshot.rows.filter { realm=="all"||it.realm==realm }
                    if(rows.isEmpty())Text("当前范围没有可确认的候选验证码。")
                    else LazyColumn(Modifier.fillMaxWidth().heightIn(max=380.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        items(rows,key={it.key}) { row->
                            Card(shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
                                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    Text(row.subject.ifBlank{"（无主题）"},maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
                                    Text(row.sender.ifBlank{"未知发件人"},maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                                    Text(row.address,style=MaterialTheme.typography.labelSmall)
                                    Text(formatTime(row.time),style=MaterialTheme.typography.labelSmall)
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        Text(row.code,modifier=Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall)
                                        TextButton(onClick={if(stillAuthorized())onCopy(row.code)else onDismiss()}){Text(MailCodeCandidate.copyAction())}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },confirmButton={TextButton(enabled=!loading,onClick={refresh++}){Text("刷新")}},
        dismissButton={TextButton(onClick=onDismiss){Text("关闭")}})
}
