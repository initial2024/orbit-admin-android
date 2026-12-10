package de.kango99w.orbitadmin

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class AdminSearchItem(val realm:String,val id:String,val mailboxId:String,val address:String,val sender:String,val subject:String,val time:Long){
    val key get()="$realm:$mailboxId:$id"
}
internal data class AdminSearchFeed(val rows:List<AdminSearchItem>,val scanned:Int,val unavailable:Int,val partial:Boolean){
    companion object {
        private fun count(o:JSONObject,k:String,max:Int):Int? {
            val n=(o.opt(k) as? Number)?.toDouble()?:return null
            return n.takeIf{it.isFinite()&&it>=0&&it<=max&&it%1.0==0.0}?.toInt()
        }
        fun parseOrdinary(o:JSONObject?):AdminSearchFeed?{
            if(o==null||o.opt("search_scope")!="active_owned_mailboxes_metadata"||count(o,"window_days",7)!=7||count(o,"scan_limit",60)!=60)return null
            val scanned=count(o,"scanned",60)?:return null
            val unavailable=count(o,"unavailable",scanned)?:return null
            val truncated=o.opt("truncated") as? Boolean?:return null
            val partial=o.opt("partial") as? Boolean?:return null
            if((truncated&&scanned!=60)||partial!=(truncated||unavailable>0))return null
            val items=o.optJSONArray("items")?:return null
            if(items.length()>scanned-unavailable)return null
            val rows=mutableListOf<AdminSearchItem>();val keys=mutableSetOf<String>()
            for(i in 0 until items.length()){
                val v=items.optJSONObject(i)?:return null
                if(v.keys().asSequence().toSet()!=setOf("id","mailbox_id","mailbox_address","sender","subject","received_at"))return null
                val id=v.opt("id") as? String?:return null
                val box=v.opt("mailbox_id") as? String?:return null
                if(!NativeInboxPolicy.isSafeId(id)||!NativeInboxPolicy.isSafeId(box))return null
                val time=(v.opt("received_at") as? Number)?.toDouble()?:return null
                if(!time.isFinite()||time<=0||time>8_640_000_000_000_000.0||time%1.0!=0.0)return null
                val address=v.opt("mailbox_address") as? String?:return null
                val sender=v.opt("sender") as? String?:return null
                val subject=v.opt("subject") as? String?:return null
                if(address.isBlank()||address.length>254||sender.length>240||subject.length>240)return null
                val row=AdminSearchItem("owned",id,box,address,sender,subject,time.toLong())
                if(!keys.add(row.key))return null
                rows+=row
            }
            return AdminSearchFeed(rows,scanned,unavailable,partial)
        }
        fun parse(o:JSONObject?,realm:String):AdminSearchFeed?{
            if(o==null||realm !in setOf("all","ordinary","private")||o.opt("search_scope")!="active_admin_mailboxes_metadata"||count(o,"window_days",7)!=7||count(o,"scan_limit_per_realm",60)!=60)return null
            val coverage=o.optJSONObject("coverage")?:return null
            val realms=if(realm=="all")setOf("private","ordinary") else setOf(realm)
            if(coverage.keys().asSequence().toSet()!=realms)return null
            val caps=mutableMapOf<String,Int>()
            var scanned=0;var unavailable=0;var partial=false
            for(kind in realms){
                val v=coverage.optJSONObject(kind)?:return null
                val n=count(v,"scanned",60)?:return null
                val u=count(v,"unavailable",n)?:return null
                val truncated=v.opt("truncated") as? Boolean?:return null
                if(truncated&&n!=60)return null
                scanned+=n;unavailable+=u;partial=partial||truncated||u>0
                caps[kind]=n-u
            }
            if(count(o,"scanned",120)!=scanned||count(o,"unavailable",120)!=unavailable||o.opt("partial")!=partial)return null
            val items=o.optJSONArray("items")?:return null
            if(items.length()>scanned-unavailable)return null
            val rows=mutableListOf<AdminSearchItem>();val keys=mutableSetOf<String>()
            for(i in 0 until items.length()){
                val v=items.optJSONObject(i)?:return null
                val kind=v.opt("realm") as? String?:return null
                val id=v.opt("id") as? String?:return null
                val box=v.opt("mailbox_id") as? String?:return null
                if(kind !in realms||!AdminNativeModels.validId(id)||!AdminNativeModels.validId(box))return null
                val cap=caps[kind]?:return null
                if(cap<=0)return null
                caps[kind]=cap-1
                val time=(v.opt("received_at") as? Number)?.toDouble()?:return null
                if(!time.isFinite()||time<=0||time>8_640_000_000_000_000.0||time%1.0!=0.0)return null
                val address=v.opt("mailbox_address") as? String?:return null
                val sender=v.opt("sender") as? String?:return null
                val subject=v.opt("subject") as? String?:return null
                if(address.isBlank()||address.length>254||sender.length>240||subject.length>240)return null
                if(v.keys().asSequence().toSet()!=setOf("realm","id","mailbox_id","mailbox_address","sender","subject","received_at"))return null
                val row=AdminSearchItem(kind,id,box,address,sender,subject,time.toLong())
                if(!keys.add(row.key))return null
                rows+=row
            }
            return AdminSearchFeed(rows,scanned,unavailable,partial)
        }
    }
}
@Composable
internal fun AdminMailSearchDialog(load:(String,String)->NativeAdminClient.Reply,stillAuthorized:()->Boolean,onDismiss:()->Unit,onUnauthorized:()->Unit,formatTime:(Long)->String,onOpen:(AdminSearchItem)->Boolean,ordinaryMode:Boolean=false){
    var query by remember{mutableStateOf("")}
    var realm by remember{mutableStateOf("all")}
    var submitted by remember{mutableStateOf<Pair<String,String>?>(null)}
    var serial by remember{mutableIntStateOf(0)}
    var feed by remember{mutableStateOf<AdminSearchFeed?>(null)}
    var loading by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var loadedAt by remember{mutableLongStateOf(0L)}
    val currentAuth by rememberUpdatedState(stillAuthorized)
    fun fresh()=loadedAt>0L&&SystemClock.elapsedRealtime()-loadedAt in 0 until 120_000L
    fun clear(){feed=null;loadedAt=0L;error="";submitted=null;loading=false}
    LaunchedEffect(Unit){
        while(currentAuth())delay(500)
        clear();onDismiss()
    }
    LaunchedEffect(serial,submitted){
        val request=submitted?:return@LaunchedEffect
        if(!currentAuth()){onDismiss();return@LaunchedEffect}
        loading=true;feed=null;loadedAt=0L;error=""
        val response=try{withContext(Dispatchers.IO){load(request.first,request.second)}}
        catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){null}
        if(!currentAuth()){clear();onDismiss();return@LaunchedEffect}
        if(response?.status==401){clear();onUnauthorized();return@LaunchedEffect}
        feed=if(response?.status==200){if(ordinaryMode)AdminSearchFeed.parseOrdinary(response.value)else AdminSearchFeed.parse(response.value,request.second)} else null
        if(feed!=null)loadedAt=SystemClock.elapsedRealtime()
        else error=when(response?.status){404,405,501,503->"搜索接口尚未上线或暂不可用";429->"请求过于频繁，请稍后再试";403->"搜索权限未通过";else->"搜索失败或响应无法核验"}
        loading=false
    }
    LaunchedEffect(loadedAt){
        if(loadedAt==0L)return@LaunchedEffect
        delay(120_000)
        feed=null;loadedAt=0L;error="结果已过期，请重新搜索。"
    }
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("跨邮箱搜索",modifier=Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall)
                    TextButton(onClick=onDismiss){Text("返回")}
                }
                Text(if(ordinaryMode)"本人未保护邮箱 · 最近7天 · 最多扫描60封 · 仅地址、发件人、主题" else "最近7天 · 每类最多扫描60封 · 仅邮箱地址、发件人、主题",style=MaterialTheme.typography.bodySmall)
                if(ordinaryMode)Text("点选结果进入对应邮箱；正文仍需在已验证列表中打开。",style=MaterialTheme.typography.labelSmall)
                OutlinedTextField(query,{query=it.take(100);clear()},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("搜索邮件")},enabled=!loading)
                if(!ordinaryMode)Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf("all" to "全部","private" to "固定邮箱","ordinary" to "临时邮箱").forEach{(key,label)->
                        FilterChip(selected=realm==key,onClick={realm=key;clear()},label={Text(label)},enabled=!loading)
                    }
                }
                Button(enabled=!loading&&query.trim().length in 2..100&&currentAuth(),onClick={submitted=query.trim() to realm;serial++;loading=true},modifier=Modifier.fillMaxWidth()){Text("搜索")}
                if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                val snapshot=feed?.takeIf{fresh()&&currentAuth()}
                if(snapshot!=null){
                    Text("已扫描 ${snapshot.scanned} 封 · 匹配 ${snapshot.rows.size} 封 · 无法读取 ${snapshot.unavailable} 封",style=MaterialTheme.typography.labelMedium)
                    if(snapshot.partial)Text("扫描截断或读取失败；结果不完整。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                    if(snapshot.rows.isEmpty())Text("本次扫描范围内没有匹配结果。")
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        items(snapshot.rows,key={it.key}){row->
                            Card(onClick={if(!currentAuth())onDismiss()else if(!fresh()){clear();error="请重新搜索"}else if(!onOpen(row))error="邮箱不在当前已核验列表或正在同步，请先刷新邮箱列表。"},modifier=Modifier.fillMaxWidth()){
                                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    Text(row.subject.ifBlank{"（无主题）"},style=MaterialTheme.typography.titleSmall,maxLines=2)
                                    Text(row.sender,style=MaterialTheme.typography.bodySmall,maxLines=2)
                                    Text(row.address,style=MaterialTheme.typography.labelSmall,maxLines=2)
                                    Text((if(ordinaryMode)"本人邮箱 · 打开邮箱" else if(row.realm=="private")"固定邮箱" else "临时邮箱")+" · "+formatTime(row.time),style=MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
