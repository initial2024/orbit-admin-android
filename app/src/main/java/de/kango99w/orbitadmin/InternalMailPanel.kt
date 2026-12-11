package de.kango99w.orbitadmin

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object InternalMailProtocol {
    const val PREFIX="/api/admin/internal-mail/"
    data class BoxItem(val id:String,val address:String)
    data class Item(val id:String,val from:String,val to:String,val subject:String,val time:Long,val expires:Long,val text:String?)
    data class Quota(val daily:Int,val minute:Int,val reset:Long)
    fun validId(v:String)=v.matches(Regex("[A-Za-z0-9_-]{8,128}"))
    private fun string(o:JSONObject,k:String,max:Int)=(o.opt(k) as? String)?.takeIf{it.length<=max}
    private fun number(o:JSONObject,k:String,max:Long):Long?{
        val n=(o.opt(k) as? Number)?.toDouble()?:return null
        return n.takeIf{it.isFinite()&&it>=0&&it<=max.toDouble()&&it%1.0==0.0}?.toLong()
    }
    private fun kind(o:JSONObject?)=o?.opt("kind")=="orbit_internal"
    fun boxes(o:JSONObject?):Pair<List<BoxItem>,Boolean>?{
        if(!kind(o)||o==null)return null
        val partial=o.opt("partial") as? Boolean?:return null
        val array=o.optJSONArray("items")?:return null
        if(array.length()>100||partial&&array.length()!=100)return null
        val items=mutableListOf<BoxItem>()
        for(i in 0 until array.length()){
            val v=array.optJSONObject(i)?:return null
            val id=string(v,"id",128)?.takeIf(::validId)?:return null
            val address=string(v,"address",254)?.takeIf{it.count{c->c=='@'}==1&&it.none{c->c.isWhitespace()||c.isISOControl()}}?:return null
            if(items.any{it.id==id||it.address==address})return null
            items+=BoxItem(id,address)
        }
        return items to partial
    }
    fun item(o:JSONObject?,body:Boolean):Item?{
        if(!kind(o)||o==null)return null
        val id=string(o,"id",128)?.takeIf(::validId)?:return null
        val from=string(o,"from",254)?.takeIf{it.contains('@')}?:return null
        val to=string(o,"to",254)?.takeIf{it.contains('@')}?:return null
        val subject=string(o,"subject",200)?:return null
        val stamp=number(o,"created_at",8_640_000_000_000_000L)?.takeIf{it>0}?:return null
        val expiry=number(o,"expires_at",8_640_000_000_000_000L)?.takeIf{it-stamp==7*86400000L}?:return null
        val text=if(body)string(o,"text",20000)?:return null else null
        if(!body&&o.has("text"))return null
        return Item(id,from,to,subject,stamp,expiry,text)
    }
    fun feed(o:JSONObject?,address:String,direction:String):Pair<List<Item>,Boolean>?{
        if(!kind(o)||o==null||direction !in listOf("inbox","sent"))return null
        val arr=o.optJSONArray("items")?:return null
        val partial=o.opt("partial") as? Boolean?:return null
        if(arr.length()>50||partial&&arr.length()!=50)return null
        val list=mutableListOf<Item>()
        for(i in 0 until arr.length()){
            val v=item(arr.optJSONObject(i),false)?:return null
            if((if(direction=="inbox")v.to else v.from)!=address||list.any{it.id==v.id})return null
            list+=v
        }
        return list to partial
    }
    fun quota(o:JSONObject?):Quota?{
        if(!kind(o)||o==null||number(o,"daily_limit",100)!=100L||number(o,"minute_limit",5)!=5L||number(o,"resend_used",0)!=0L)return null
        return Quota(number(o,"daily_used",100)?.toInt()?:return null,number(o,"minute_used",5)?.toInt()?:return null,number(o,"reset_at",8_640_000_000_000_000L)?:return null)
    }
    fun receipt(o:JSONObject?):String?{
        if(!kind(o)||o==null||o.opt("status")!="stored_internal"||o.opt("replayed") !is Boolean)return null
        val stamp=number(o,"created_at",8_640_000_000_000_000L)?:return null
        if(number(o,"expires_at",8_640_000_000_000_000L)!=stamp+7*86400000L)return null
        return string(o,"id",128)?.takeIf(::validId)
    }
}
@Composable
internal fun InternalMailPanel(load:(String,JSONObject)->NativeAdminClient.Reply,stillAuthorized:()->Boolean,onDismiss:()->Unit,onUnauthorized:()->Unit,onCreateMailbox:(()->Unit)?=null,onOpenFriends:(()->Unit)?=null){
    val auth by rememberUpdatedState(stillAuthorized)
    val scope=rememberCoroutineScope()
    var boxes by remember{mutableStateOf<List<InternalMailProtocol.BoxItem>>(emptyList())}
    var moreBoxes by remember{mutableStateOf(false)}
    var selected by remember{mutableStateOf("")}
    var target by remember{mutableStateOf("")}
    var tab by remember{mutableStateOf(0)}
    var busy by remember{mutableStateOf(false)}
    var available by remember{mutableStateOf(false)}
    var note by remember{mutableStateOf("尚未取得服务器回执")}
    var quota by remember{mutableStateOf<InternalMailProtocol.Quota?>(null)}
    var rows by remember{mutableStateOf<List<InternalMailProtocol.Item>>(emptyList())}
    var more by remember{mutableStateOf(false)}
    var feedLoaded by remember{mutableStateOf(false)}
    var refreshRevision by remember{mutableIntStateOf(0)}
    var lastReceipt by remember{mutableStateOf<String?>(null)}
    var detail by remember{mutableStateOf<InternalMailProtocol.Item?>(null)}
    var subject by remember{mutableStateOf("")}
    var body by remember{mutableStateOf("")}
    var pending by remember{mutableStateOf<JSONObject?>(null)}
    var confirm by remember{mutableStateOf(false)}
    var discard by remember{mutableStateOf(false)}
    var boxMenu by remember{mutableStateOf(false)}
    var targetMenu by remember{mutableStateOf(false)}
    var boxQuery by remember{mutableStateOf("")}
    var targetQuery by remember{mutableStateOf("")}
    val active=boxes.firstOrNull{it.id==selected}
    val destination=boxes.firstOrNull{it.id==target}
    val direction=if(tab==0)"inbox" else "sent"
    fun request(op:String,p:JSONObject=JSONObject(),done:(NativeAdminClient.Reply)->Unit){
        if(busy||!auth())return
        busy=true
        scope.launch{
            val result=try{withContext(Dispatchers.IO){load(InternalMailProtocol.PREFIX+op,p)}}
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){NativeAdminClient.Reply(503,null,"NETWORK")}
            if(!auth()){onDismiss();return@launch}
            busy=false
            if(result.status==401){onUnauthorized();return@launch}
            done(result)
        }
    }
    fun refreshBoxes(append:Boolean=false){
        val tail=if(append)boxes.lastOrNull()?:return else null
        if(append&&!moreBoxes)return
        val payload=JSONObject()
        if(tail!=null)payload.put("after_address",tail.address).put("after_id",tail.id)
        if(!append){rows=emptyList();more=false;feedLoaded=false;detail=null;quota=null;moreBoxes=false}
        request("mailboxes",payload){r->
            val value=if(r.status==200)InternalMailProtocol.boxes(r.value) else null
            val incoming=value?.first
            val valid=incoming!=null&&(!append||incoming.none{item->boxes.any{it.id==item.id||it.address==item.address}})
            if(!valid||value==null||incoming==null){
                if(!append){available=false;boxes=emptyList();selected="";target=""}
                note="无法核验邮箱列表；可重试"
            }else{
                available=true;boxes=if(append)boxes+incoming else incoming;moreBoxes=value.second
                if(boxes.none{it.id==selected})selected=boxes.firstOrNull()?.id.orEmpty()
                if(boxes.none{it.id==target})target=""
                note="已核验 ${boxes.size} 个内部邮箱"+if(moreBoxes)" · 可加载更多" else ""
                if(!append)refreshRevision++
            }
        }
    }
    fun refreshFeed(append:Boolean=false){
        val box=active?:return
        val payload=JSONObject().put("mailbox_id",box.id)
        val tail=if(append)rows.lastOrNull()?:return else null
        if(append&&!more)return
        if(tail!=null)payload.put("before_created_at",tail.time).put("before_id",tail.id)
        detail=null
        if(!append){rows=emptyList();more=false;feedLoaded=false}
        request(direction,payload){r->
            val feed=if(r.status==200)InternalMailProtocol.feed(r.value,box.address,direction) else null
            val incoming=feed?.first
            val valid=incoming!=null&&(tail==null||incoming.all{it.time<tail.time||it.time==tail.time&&it.id<tail.id})&&incoming.zipWithNext().all{(a,b)->a.time>b.time||a.time==b.time&&a.id>b.id}&&(!append||incoming.none{item->rows.any{it.id==item.id}})
            if(valid&&feed!=null&&incoming!=null){
                rows=if(append)rows+incoming else incoming
                more=feed.second;feedLoaded=true
                note="已读取内部邮件 · ${rows.size} 封"+if(more)" · 可加载更多" else ""
            }else note="无法读取或核验内部邮件；可重试"
        }
    }
    fun refreshQuota(){
        request("quota"){r->quota=if(r.status==200)InternalMailProtocol.quota(r.value)else null;if(quota==null)note="内部额度暂不可核验"}
    }
    fun send(){
        if(!available||busy||!auth())return
        val from=active?:return;val to=destination?:return
        if(subject.isBlank()||body.isBlank())return
        val payload=pending?:JSONObject().put("request_id",java.util.UUID.randomUUID().toString()).put("from_mailbox_id",from.id).put("to_mailbox_id",to.id).put("subject",subject).put("text",body)
        pending=payload;lastReceipt=null
        request("send",payload){r->
            val id=if(r.status in listOf(200,201))InternalMailProtocol.receipt(r.value) else null
            if(id==null){note=if(r.status==429)"达到内部额度限制；可在额度恢复后使用同一请求重试" else "未获得有效投递回执；重试将沿用同一请求"}
            else{pending=null;subject="";body="";target="";quota=null;tab=1;rows=emptyList();more=false;feedLoaded=false;lastReceipt=id.take(12);note="服务器确认内部投递"}
        }
    }
    LaunchedEffect(Unit){refreshBoxes();while(auth())delay(500);onDismiss()}
    var quotaAttempted by remember(available,refreshRevision,lastReceipt){mutableStateOf(false)}
    LaunchedEffect(available,busy,quotaAttempted,tab){
        if(available&&!busy&&!quotaAttempted&&tab!=2&&quota==null){
            delay(350);quotaAttempted=true;refreshQuota()
        }
    }
    LaunchedEffect(available,selected,tab,refreshRevision){
        if(available&&active!=null&&pending==null){
            if(tab==2)refreshQuota() else refreshFeed()
        }
    }
    Dialog(onDismissRequest={if(!busy&&pending==null)onDismiss()},properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
      Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){Text("内部邮件",style=MaterialTheme.typography.titleLarge);Text("自有邮箱 · 独立投递",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                TextButton(enabled=!busy&&pending==null,onClick=onDismiss){Text("返回")}
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                listOf("收件箱","发件箱","写信").forEachIndexed{i,label->
                    FilterChip(selected=tab==i,enabled=!busy&&pending==null,onClick={if(tab!=i){tab=i;detail=null;rows=emptyList();more=false;feedLoaded=false}},label={Text(label,maxLines=1)},modifier=Modifier.weight(1f))
                }
            }
            if(onOpenFriends!=null)TextButton(enabled=!busy&&pending==null&&subject.isBlank()&&body.isBlank()&&target.isBlank(),onClick={if(auth())onOpenFriends()}){Text("好友中心 · 切换个人身份")}
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(note,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=3,overflow=TextOverflow.Ellipsis)
            if(!available){Button(enabled=!busy,onClick={refreshBoxes()}){Text("重试连接")}}
            else{
                Box{
                    OutlinedButton(enabled=!busy&&pending==null,onClick={boxQuery="";boxMenu=true},modifier=Modifier.fillMaxWidth()){Text((if(tab==2)"发件： " else "")+(active?.address?:"选择内部邮箱")+" ▾",maxLines=1,overflow=TextOverflow.Ellipsis)}
                    DropdownMenu(expanded=boxMenu,onDismissRequest={boxMenu=false},modifier=Modifier.widthIn(max=320.dp)){
                        OutlinedTextField(boxQuery,{boxQuery=it.take(254)},label={Text("输入或搜索邮箱")},singleLine=true,modifier=Modifier.padding(8.dp))
                        val matches=boxes.filter{it.address.contains(boxQuery.trim(),ignoreCase=true)}
                        matches.forEach{b->DropdownMenuItem(text={Text(b.address)},onClick={boxMenu=false;if(selected!=b.id){selected=b.id;detail=null;rows=emptyList();more=false;feedLoaded=false;lastReceipt=null}})}
                        if(matches.isEmpty())Text("没有匹配的已授权邮箱",Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall)
                        if(moreBoxes)DropdownMenuItem(text={Text("加载更多授权邮箱")},onClick={boxMenu=false;refreshBoxes(true)})
                        DropdownMenuItem(text={Text("重新读取邮箱")},onClick={boxMenu=false;refreshBoxes()})
                    }
                }
                if(onCreateMailbox!=null)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("仅已授权固定邮箱",Modifier.weight(1f),style=MaterialTheme.typography.labelSmall);TextButton(enabled=!busy&&pending==null,onClick={onCreateMailbox()}){Text("＋ 新建邮箱")}}
                if(moreBoxes)TextButton(enabled=!busy&&pending==null,onClick={refreshBoxes(true)}){Text("加载更多可用邮箱")}
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(quota?.let{"今日 ${it.daily}/100 · 60秒 ${it.minute}/5"}?:"内部额度 · 未查询",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                    Text("Resend 0",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                    TextButton(enabled=!busy,onClick={refreshQuota()}){Text("更新") }
                }
                if(tab==2||detail!=null){
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    if(tab==2){
                        Box{
                            OutlinedButton(enabled=!busy&&pending==null,onClick={targetQuery="";targetMenu=true},modifier=Modifier.fillMaxWidth()){Text(destination?.address?:"选择内部收件人")}
                            DropdownMenu(expanded=targetMenu,onDismissRequest={targetMenu=false},modifier=Modifier.widthIn(max=320.dp)){
                                OutlinedTextField(targetQuery,{targetQuery=it.take(254)},label={Text("手动输入收件地址")},singleLine=true,modifier=Modifier.padding(8.dp))
                                val matches=boxes.filter{it.address.contains(targetQuery.trim(),ignoreCase=true)}
                                matches.forEach{b->DropdownMenuItem(text={Text(b.address)},modifier=Modifier.testTag("internal-recipient-"+b.id),onClick={targetMenu=false;target=b.id})}
                                if(matches.isEmpty())Text("此地址不在已加载的授权邮箱中",Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall)
                                if(moreBoxes)DropdownMenuItem(text={Text("加载更多授权邮箱")},onClick={targetMenu=false;refreshBoxes(true)})
                            }
                        }
                        OutlinedTextField(subject,{subject=it.take(200)},enabled=!busy&&pending==null,label={Text("主题")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(body,{body=it.take(20000)},enabled=!busy&&pending==null,label={Text("正文 · 纯文本")},minLines=5,maxLines=12,modifier=Modifier.fillMaxWidth())
                        Button(enabled=!busy&&active!=null&&destination!=null&&subject.isNotBlank()&&body.isNotBlank(),onClick={confirm=true},modifier=Modifier.fillMaxWidth()){Text(if(pending==null)"确认内部投递" else "重试同一请求")}
                        if(pending!=null)TextButton(enabled=!busy,onClick={discard=true}){Text("放弃本次重试",color=MaterialTheme.colorScheme.error)}
                    }else if(detail!=null){
                        val v=detail!!
                        TextButton(onClick={detail=null}){Text("返回内部列表")}
                        Text("内部邮件 · 非外部收信",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                        Text(v.subject,style=MaterialTheme.typography.titleLarge)
                        Text("发件："+v.from,style=MaterialTheme.typography.bodySmall)
                        Text("收件："+v.to,style=MaterialTheme.typography.bodySmall)
                        Text(java.time.Instant.ofEpochMilli(v.time).atZone(java.time.ZoneId.systemDefault()).toString(),style=MaterialTheme.typography.labelSmall)
                        HorizontalDivider()
                        androidx.compose.foundation.text.selection.SelectionContainer{Text(v.text.orEmpty(),style=MaterialTheme.typography.bodyLarge)}
                        val replyTo=boxes.firstOrNull{it.address==if(tab==0)v.from else v.to}
                        TextButton(enabled=!busy&&replyTo!=null,onClick={target=replyTo?.id.orEmpty();subject=("Re: "+v.subject).take(200);body="";detail=null;tab=2}){Text("内部回复")}
                        TextButton(enabled=!busy,onClick={target="";subject=("Fwd: "+v.subject).take(200);body=("内部转发 · 原发件人 "+v.from+"\n\n"+v.text.orEmpty()).take(20000);detail=null;tab=2}){Text("内部转发")}
                    }
                }
                }else{
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        item{
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Text(if(tab==0)"内部收件箱" else "内部发件箱",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                                TextButton(enabled=!busy&&active!=null,onClick={refreshFeed()}){Text("刷新")}
                            }
                            if(tab==1&&lastReceipt!=null)Text("投递已确认 · "+lastReceipt+" · Resend 用量不变",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                            if(rows.isEmpty())Text(if(busy)"正在读取…" else if(feedLoaded)"暂无内部邮件" else "未取得列表，请刷新重试",style=MaterialTheme.typography.bodySmall)
                        }
                        items(rows,key={it.id}){v->
                            Card(modifier=Modifier.fillMaxWidth(),onClick={
                                val b=active
                                if(b!=null)request("read",JSONObject().put("mailbox_id",b.id).put("direction",direction).put("id",v.id)){r->
                                    detail=if(r.status==200)InternalMailProtocol.item(r.value,true)?.takeIf{it.id==v.id&&it.from==v.from&&it.to==v.to}else null
                                    if(detail==null)note="详情不可用或回执不匹配"
                                }
                            },enabled=!busy,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
                                Column(Modifier.padding(horizontal=12.dp,vertical=9.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                        Text(if(tab==0)v.from else v.to,Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        Text(java.time.Instant.ofEpochMilli(v.time).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")),style=MaterialTheme.typography.labelSmall)
                                    }
                                    Text(v.subject,style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                                }
                            }
                            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                        }
                        if(more)item{OutlinedButton(enabled=!busy,onClick={refreshFeed(true)},modifier=Modifier.fillMaxWidth()){Text("加载更早的内部邮件")}}
                    }
                }
                Text("仅授权邮箱 · 保留7天 · 无外部投递",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
      }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("确认内部投递？")},text={Text("发件：${active?.address}\n收件：${destination?.address}\n主题：$subject\n仅存入内部信箱，不调用外部服务。")},confirmButton={TextButton(enabled=!busy,onClick={confirm=false;send()}){Text("确认")}},dismissButton={TextButton(onClick={confirm=false}){Text("取消")}})
    if(discard)AlertDialog(onDismissRequest={discard=false},title={Text("放弃同一请求重试？")},text={Text("原请求可能已投递成功。请先查询内部发件记录；再次发送新请求可能产生重复邮件。")},confirmButton={TextButton(onClick={discard=false;pending=null;subject="";body="";target="";tab=1;rows=emptyList();more=false;note="请查询内部发件记录核对"}){Text("放弃并查询")}},dismissButton={TextButton(onClick={discard=false}){Text("保留")}})
}
