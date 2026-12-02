package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import kotlinx.coroutines.delay
import android.os.SystemClock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

internal data class AdminVerificationItem(val realm:String,val id:String,val mailboxId:String,
    val address:String,val sender:String,val subject:String,val code:String,val time:Long) {
    val key get() = "$realm:$mailboxId:$id"
}
internal data class AdminVerificationFeed(val rows:List<AdminVerificationItem>,val scanned:Int,val unavailable:Int) {
    companion object {
        private val safeId=Regex("^[a-zA-Z0-9-]{8,64}$")
        private val safeCode=Regex("^[A-Za-z0-9-]{4,16}$")
        private fun integer(value:JSONObject,key:String):Long? {
            val number=value.opt(key) as? Number ?: return null
            val d=number.toDouble()
            return if(d.isFinite() && d >= 0 && d <= 8_640_000_000_000_000.0 && d % 1.0 == 0.0) d.toLong() else null
        }
        fun parse(value:JSONObject?):AdminVerificationFeed? {
            if(value==null || integer(value,"window_hours")!=24L || integer(value,"scan_limit_per_realm")!=30L)return null
            val items=value.optJSONArray("items")?:return null
            val scanCount=integer(value,"scanned")?:return null
            val unreadable=integer(value,"unavailable")?:return null
            if(scanCount !in 0L..60L || unreadable !in 0L..scanCount || items.length().toLong()>scanCount-unreadable)return null
            val scanned=scanCount.toInt()
            val unavailable=unreadable.toInt()
            val rows=mutableListOf<AdminVerificationItem>()
            val keys=mutableSetOf<String>()
            for(i in 0 until items.length()) {
                val item=items.optJSONObject(i)?:return null
                val realm=item.opt("realm") as? String ?:return null
                val id=item.opt("id") as? String ?:return null
                val mailbox=item.opt("mailbox_id") as? String ?:return null
                val code=item.opt("code") as? String ?:return null
                val received=integer(item,"received_at")?:return null
                if(realm !in setOf("ordinary","private") || !safeId.matches(id)||!safeId.matches(mailbox)||
                    !safeCode.matches(code))return null
                val row=AdminVerificationItem(realm,id,mailbox,item.optString("mailbox_address").take(254),
                    item.optString("sender").take(240),item.optString("subject").take(240),code,received)
                if(!keys.add(row.key))return null
                rows.add(row)
            }
            return AdminVerificationFeed(rows,scanned,unavailable)
        }
    }
}

private fun adminVerificationText(simplified:String,traditional:String,english:String):String {
    val locale=Locale.getDefault()
    return when {
        MailCodeCandidate.isTraditionalChinese(locale) -> traditional
        locale.language.equals("en",ignoreCase=true) -> english
        else -> simplified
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
    val t:(String,String,String)->String={zh,hant,en->adminVerificationText(zh,hant,en)}
    var refresh by remember { mutableIntStateOf(0) }
    var feed by remember { mutableStateOf<AdminVerificationFeed?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadedAt by remember { mutableLongStateOf(0L) }
    fun fresh():Boolean = loadedAt>0L && SystemClock.elapsedRealtime()-loadedAt in 0 until 120_000L
    var error by remember { mutableStateOf("") }
    var realm by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(refresh) {
        loading=true;feed=null;loadedAt=0L;error=""
        val response=try { withContext(Dispatchers.IO) { load() } }
        catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){
            if(!stillAuthorized()){onDismiss();return@LaunchedEffect}
            error=t("验证码中心暂不可用，未显示旧结果。","驗證碼中心暫時無法使用，未顯示舊結果。","Verification center unavailable; stale results were not shown.")
            loading=false;return@LaunchedEffect
        }
        if(!stillAuthorized()){onDismiss();return@LaunchedEffect}
        if(response.status in listOf(401,403,423)){onUnauthorized();return@LaunchedEffect}
        feed=if(response.status==200) AdminVerificationFeed.parse(response.value) else null
        if(feed==null)error=t("验证码中心暂不可用（HTTP ${response.status}），未显示旧结果。",
            "驗證碼中心暫時無法使用（HTTP ${response.status}），未顯示舊結果。",
            "Verification center unavailable (HTTP ${response.status}); stale results were not shown.")
        if(feed!=null)loadedAt=SystemClock.elapsedRealtime()
        loading=false
    }
    LaunchedEffect(loadedAt) {
        if(loadedAt==0L)return@LaunchedEffect
        while(fresh()&&stillAuthorized())delay(1000L)
        feed=null;loadedAt=0L
        if(!stillAuthorized()){onDismiss();return@LaunchedEffect}
        error=t("验证码列表已过期，请刷新。","驗證碼清單已過期，請重新整理。","Code list expired. Refresh to continue.")
    }
    AlertDialog(onDismissRequest=onDismiss,
        title={Text(t("验证码中心","驗證碼中心","Verification codes"),style=MaterialTheme.typography.titleLarge)},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text(t("最近 24 小时 · 每类邮箱最多扫描 30 封邮件 · 候选码不代表发件人可信。",
                    "最近 24 小時 · 每類信箱最多掃描 30 封郵件 · 候選碼不代表寄件者可信。",
                    "Last 24 hours · Up to 30 messages per mailbox type · A code does not verify the sender."),
                    style=MaterialTheme.typography.bodySmall)
                Row(modifier=Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("all" to t("全部","全部","All"),
                        "private" to t("固定邮箱","固定信箱","Private"),
                        "ordinary" to t("临时邮箱","臨時信箱","Temporary")).forEach { (key,label)->
                        FilterChip(selected=realm==key,onClick={realm=key},label={Text(label)})
                    }
                }
                OutlinedTextField(value=query,onValueChange={query=it.take(120)},
                    modifier=Modifier.fillMaxWidth(),singleLine=true,
                    label={Text(t("搜索邮箱、发件人、主题或验证码","搜尋信箱、寄件者、主旨或驗證碼","Search mailbox, sender, subject or code"))})
                if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
                val snapshot=feed?.takeIf{fresh()&&stillAuthorized()}
                if(snapshot!=null){
                    Text(t("已扫描 ${snapshot.scanned} 封","已掃描 ${snapshot.scanned} 封","Scanned ${snapshot.scanned}")+
                        if(snapshot.unavailable>0)t(" · ${snapshot.unavailable} 封读取失败",
                            " · ${snapshot.unavailable} 封讀取失敗"," · ${snapshot.unavailable} unreadable") else "",
                        style=MaterialTheme.typography.labelSmall)
                    val needle=query.trim()
                    val rows=snapshot.rows.filter { row ->
                        (realm=="all"||row.realm==realm) && (needle.isBlank() ||
                            listOf(row.address,row.sender,row.subject,row.code).any { it.contains(needle,ignoreCase=true) })
                    }
                    if(rows.isEmpty())Text(if(needle.isNotBlank())
                        t("没有匹配的邮件或验证码。","找不到符合的郵件或驗證碼。","No matching mail or code.")
                        else if(snapshot.rows.isEmpty())
                        t("最近 24 小时没有可确认的候选验证码。","最近 24 小時沒有可確認的候選驗證碼。",
                            "No confirmed code candidates in the last 24 hours.")
                        else t("当前范围没有可确认的候选验证码。","目前範圍沒有可確認的候選驗證碼。",
                            "No confirmed code candidates in this filter."))
                    else LazyColumn(Modifier.fillMaxWidth().heightIn(max=380.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        items(rows,key={it.key}) { row->
                            Card(shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
                                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    Text(row.subject.ifBlank{t("（无主题）","（無主旨）","(No subject)")},
                                        maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
                                    Text(row.sender.ifBlank{t("未知发件人","未知寄件者","Unknown sender")},
                                        maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                                    Text(row.address,style=MaterialTheme.typography.labelSmall)
                                    Text((if(row.realm=="private")t("固定邮箱","固定信箱","Private") else t("临时邮箱","臨時信箱","Temporary"))+" · "+formatTime(row.time),style=MaterialTheme.typography.labelSmall)
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        Text(row.code,modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                                        TextButton(onClick={if(!stillAuthorized())onDismiss()else if(fresh())onCopy(row.code)else{feed=null;loadedAt=0L;error=t("请刷新验证码列表。","請重新整理驗證碼清單。","Refresh the code list.")}}) {
                                            Text(t("复制","複製","Copy"))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },confirmButton={TextButton(enabled=!loading,onClick={refresh++}){Text(t("刷新","重新整理","Refresh"))}},
        dismissButton={TextButton(onClick=onDismiss){Text(t("关闭","關閉","Close"))}})
}
