package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import java.util.UUID

private data class InternalAction(val op:String,val data:JSONObject,val title:String)
private data class InternalDraft(val target:String,val subject:String,val body:String)
private fun dateLabel(time:Long)=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(time))
private fun json(vararg pairs:Pair<String,Any>):JSONObject=JSONObject().apply{pairs.forEach{put(it.first,it.second)}}

@Composable
private fun AccountBoxPicker(boxes:List<NativeAccountInternalProtocol.Box>,selected:String,onSelect:(String)->Unit,enabled:Boolean){
    var open by remember{mutableStateOf(false)}
    Box {
        OutlinedButton(onClick={open=true},enabled=enabled&&boxes.isNotEmpty(),modifier=Modifier.fillMaxWidth()){
            Text(boxes.firstOrNull{it.id==selected}?.address?:"没有可用邮箱",maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
            boxes.forEach{box->DropdownMenuItem(text={Text(box.address,maxLines=1)},onClick={open=false;onSelect(box.id)})}
        }
    }
}

@Composable
internal fun NativeAccountInternalWorkspace(
    isCurrent:()->Boolean,
    operate:(String,JSONObject,String,String)->NativeDeviceClient.Response,
    writesEnabled:Boolean,
    initialTab:String="inbox",
    onClose:()->Unit
){
    val scope=rememberCoroutineScope()
    var boxes by remember{mutableStateOf<List<NativeAccountInternalProtocol.Box>>(emptyList())}
    var selected by remember{mutableStateOf("")}
    var quota by remember{mutableStateOf<NativeAccountInternalProtocol.Quota?>(null)}
    var tab by remember{mutableStateOf(if(initialTab=="friends")"friends" else "inbox")}
    var page by remember{mutableStateOf<List<NativeAccountInternalProtocol.Mail>>(emptyList())}
    var cursor by remember{mutableStateOf<JSONObject?>(null)}
    var pageLoaded by remember{mutableStateOf(false)}
    var detail by remember{mutableStateOf<NativeAccountInternalProtocol.Mail?>(null)}
    var subject by remember{mutableStateOf("")}
    var body by remember{mutableStateOf("")}
    var target by remember{mutableStateOf("")}
    var pendingSend by remember{mutableStateOf<JSONObject?>(null)}
    var senderReconfirmation by remember{mutableStateOf(false)}
    var replacementDraft by remember{mutableStateOf<InternalDraft?>(null)}
    var discard by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var notice by remember{mutableStateOf("等待核实授权邮箱")}
    var action by remember{mutableStateOf<InternalAction?>(null)}
    var password by remember{mutableStateOf("")}
    var totp by remember{mutableStateOf("")}
    var name by remember{mutableStateOf("")}
    var bio by remember{mutableStateOf("")}
    var strangers by remember{mutableStateOf(true)}
    var share by remember{mutableStateOf(false)}
    var profileLoaded by remember{mutableStateOf(false)}
    var discover by remember{mutableStateOf(false)}
    var acknowledged by remember{mutableStateOf(false)}
    var gender by remember{mutableStateOf("undisclosed")}
    var topics by remember{mutableIntStateOf(0)}
    var friendBox by remember{mutableStateOf("")}
    var friendLoaded by remember{mutableStateOf(false)}
    var savedDiscovery by remember{mutableStateOf<NativeAccountInternalProtocol.Discovery?>(null)}
    var friendConfigExpanded by remember{mutableStateOf(false)}
    var match by remember{mutableStateOf<NativeAccountInternalProtocol.Friend?>(null)}
    var friends by remember{mutableStateOf<List<NativeAccountInternalProtocol.Friend>>(emptyList())}
    var blocks by remember{mutableStateOf<List<NativeAccountInternalProtocol.Block>>(emptyList())}
    var reportReason by remember{mutableStateOf("spam")}
    var discardClose by remember{mutableStateOf(false)}
    var discardDraftClose by remember{mutableStateOf(false)}
    var showDeliveryDetails by remember{mutableStateOf(false)}
    var appealsExpanded by remember{mutableStateOf(false)}
    var appealPage by remember{mutableStateOf<List<NativeAccountInternalProtocol.AppealCase>?>(null)}
    var appealNext by remember{mutableStateOf<JSONObject?>(null)}
    var appealCase by remember{mutableStateOf<String?>(null)}
    var appealStatement by remember{mutableStateOf("")}
    val active=boxes.firstOrNull{it.id==selected}
    val hasDraft=target.isNotBlank()||subject.isNotBlank()||body.isNotBlank()
    fun requestClose(){
        if(busy)return
        when {
            pendingSend!=null -> discardClose=true
            hasDraft -> discardDraftClose=true
            else -> onClose()
        }
    }
    suspend fun api(op:String,payload:JSONObject=JSONObject(),pwd:String="",otp:String=""):JSONObject {
        if(!isCurrent())throw IllegalStateException("设备授权已切换")
        val res=withContext(Dispatchers.IO){operate(op,payload,pwd,otp)}
        if(!isCurrent())throw IllegalStateException("设备授权已切换")
        if(res.status !in 200..299)throw IllegalStateException(when(res.error){
            "NATIVE_INTERNAL_STEP_UP"->"二次验证未通过，请使用当前账号密码或有效动态验证码。"
            "NATIVE_INTERNAL_MAIL_DISABLED","NATIVE_INTERNAL_MAIL_WRITE_DISABLED"->"服务器尚未开放此项原生功能。"
            "NATIVE_INTERNAL_STATE_UNCONFIRMED"->"未获得可靠回执。请核对服务器记录；不要直接新建重复请求。"
            "APPEALS_DISABLED"->"服务器尚未开放申诉。"
            "APPEAL_WINDOW_ENDED"->"已超出申诉期限。"
            "APPEAL_LIMIT_OR_STATE"->"已达当日申诉上限或案件状态已变更。"
            "REPORT_LIMIT_OR_RESTRICTION"->"举报额度已达上限或暂受限制；不会自动重试。"
            "DELIVERY_UNAVAILABLE","INTERNAL_QUOTA_OR_STATE_LIMIT"->"内部投递不可用，可能是额度、联系权限或邮箱状态限制。"
            else->when(res.status){401->"设备或账号授权失效。";429->"操作频率或额度已达到限制。";403->"服务器未授权此操作。";else->"未获得有效服务器回执（HTTP ${res.status}）。"}
        })
        return NativeAccountInternalProtocol.envelope(res.value)?:throw IllegalStateException("服务器响应不符合约定")
    }
    suspend fun updateQuota(){
        quota=null
        quota=NativeAccountInternalProtocol.quota(api("quota"))?:throw IllegalStateException("额度响应无效")
    }
    suspend fun loadBoxes(){
        val previous=boxes.firstOrNull{it.id==selected}
        val fresh=NativeAccountInternalProtocol.boxes(api("mailboxes"))?:throw IllegalStateException("邮箱响应无效")
        val current=fresh.firstOrNull{it.id==selected}
        boxes=fresh
        val protectDraft=target.isNotBlank()||subject.isNotBlank()||body.isNotBlank()||pendingSend!=null
        if(protectDraft&&(current==null||previous!=null&&previous.address!=current.address)){
            senderReconfirmation=true
            // Do not substitute another sender or discard the draft.
            page=emptyList();cursor=null;pageLoaded=false;detail=null
        }else if(!protectDraft){
            senderReconfirmation=false
            if(current==null)selected=boxes.firstOrNull()?.id?:""
        }
        if(boxes.none{it.id==friendBox})friendBox=boxes.firstOrNull()?.id?:""
    }
    suspend fun loadPage(append:Boolean=false){
        val box=boxes.firstOrNull{it.id==selected}
        if(!append){
            pageLoaded=false
            page=emptyList()
            cursor=null
        }
        if(box==null)return
        val data=json("mailbox_id" to box.id)
        if(append){val c=cursor?:return;data.put("before_id",c.getString("before_id")).put("before_created_at",c.getLong("before_created_at"))}
        val p=NativeAccountInternalProtocol.page(api(tab,data))?:throw IllegalStateException("邮件列表响应无效")
        if(p.items.any{if(tab=="inbox")it.to!=box.address else it.from!=box.address})throw IllegalStateException("邮件归属不符")
        page=if(append)(page+p.items).distinctBy{it.id}else p.items
        cursor=p.cursor
        pageLoaded=true
    }
    suspend fun loadFriends(){
        friendLoaded=false;savedDiscovery=null;match=null
        val s=NativeAccountInternalProtocol.discovery(api("friends-settings"))?:throw IllegalStateException("好友设置响应无效")
        val f=NativeAccountInternalProtocol.friends(api("friends-list"))?:throw IllegalStateException("好友列表响应无效")
        discover=s.enabled;acknowledged=false;gender=s.gender;topics=s.topics
        friendBox=if(boxes.any{it.id==s.mailbox})s.mailbox else boxes.firstOrNull()?.id?:""
        friends=f;match=null;savedDiscovery=s;friendLoaded=true
        friendConfigExpanded=!s.enabled||boxes.none{it.id==s.mailbox}
    }
    suspend fun loadAppeals(more:Boolean=false){
        if(quota?.appealsEnabled!=true)return
        val args=if(more)appealNext?:return else JSONObject()
        val loaded=NativeAccountInternalProtocol.appeals(api("appeals-list",args))
            ?:throw IllegalStateException("申诉记录响应无效")
        appealPage=if(more)(appealPage.orEmpty()+loaded.items).distinctBy{it.id}else loaded.items
        appealNext=loaded.next
    }
    suspend fun loadSettings(){
        profileLoaded=false
        val p=NativeAccountInternalProtocol.profile(api("profile"))?:throw IllegalStateException("简介响应无效")
        val b=NativeAccountInternalProtocol.blocks(api("blocks"))?:throw IllegalStateException("拉黑列表响应无效")
        name=p.name;bio=p.bio;strangers=p.strangers;share=p.share;blocks=b;profileLoaded=true
    }
    suspend fun refresh(){
        detail=null;quota=null;loadBoxes();updateQuota()
        when(tab){"inbox","sent"->loadPage();"friends"->loadFriends();"settings"->loadSettings()}
        notice=if(senderReconfirmation)"草稿原发件邮箱已变更或不可用，请重新选择。" else "已核实服务器状态"
    }
    fun run(work:suspend ()->Unit){
        if(busy||!isCurrent())return
        busy=true
        scope.launch {
            try{work()}
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){if(isCurrent())notice=e.message?.take(180)?:"操作未确认"}
            finally{busy=false;if(!isCurrent())onClose()}
        }
    }
    fun selectTab(next:String){
        if(busy||pendingSend!=null&&next!="compose")return
        tab=next;detail=null;page=emptyList();cursor=null;pageLoaded=false
        when(next){
            "inbox","sent"->run{loadPage()}
            "friends"->run{loadFriends()}
            "settings"->run{loadSettings()}
            "compose"->run{updateQuota()}
        }
    }
    fun applyDraft(next:InternalDraft){
        if(busy||!writesEnabled||pendingSend!=null||!isCurrent())return
        target=next.target;subject=next.subject;body=next.body
        selectTab("compose")
    }
    fun startDraft(next:InternalDraft){
        if(busy||!writesEnabled||pendingSend!=null||!isCurrent())return
        if(hasDraft)replacementDraft=next else applyDraft(next)
    }
    fun ask(op:String,data:JSONObject,title:String){
        if(busy||!writesEnabled||!isCurrent()||op !in NativeAccountInternalProtocol.writes)return
        password="";totp="";action=InternalAction(op,data,title)
    }
    fun friendAction(op:String,f:NativeAccountInternalProtocol.Friend,title:String,accept:Boolean?=null){
        val p=json("token" to f.token);if(accept!=null)p.put("accept",accept)
        ask(op,p,title)
    }
    fun send(){
        val existing=pendingSend
        if(senderReconfirmation){notice="请先核实原发件邮箱，不能自动切换。";return}
        if(existing!=null){ask("send",existing,"核实并重试原内部邮件请求");return}
        val from=active?:return
        val to=NativeAccountInternalProtocol.address(target.trim())?:return
        if(subject.isBlank()||body.isBlank()||to.equals(from.address,true))return
        val q=quota
        if(q==null||q.used>=q.limit||q.minute>=1){notice="当前额度未核实或已满，请先刷新";return}
        val p=json("request_id" to UUID.randomUUID().toString(),"from_mailbox_id" to from.id,
            "to_address" to to,"subject" to subject,"text" to body)
        ask("send",p,"确认内部投递：${from.address} → $to")
    }
    LaunchedEffect(Unit){run{refresh()};while(isCurrent()){delay(400)};onClose()}
    Dialog(onDismissRequest={requestClose()},properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
        Surface(modifier=Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    Text("内部邮件 · 好友",style=MaterialTheme.typography.titleLarge)
                    TextButton(onClick={requestClose()},enabled=!busy){Text("关闭")}
                }
                Text("仅当前普通账号 · 独立额度 · 不消耗 Resend",style=MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    listOf("inbox" to "收件","sent" to "发件","compose" to "写信","friends" to "好友","settings" to "设置").forEach{(id,label)->
                        FilterChip(
                            selected=tab==id,onClick={selectTab(id)},label={Text(label)},
                            enabled=!busy&&(pendingSend==null||id=="compose")&&(id!="compose"||writesEnabled)
                        )
                    }
                }
                val q=quota
                Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Text(if(q!=null)"今日 ${q.used}/${q.limit} · 每分钟 ${q.minute}/1" else "额度尚未核实",
                        Modifier.weight(1f),style=MaterialTheme.typography.labelSmall)
                    TextButton(onClick={showDeliveryDetails=!showDeliveryDetails}){Text(if(showDeliveryDetails)"收起" else "详情")}
                }
                if(showDeliveryDetails){
                    val reportUsed=q?.reportUsed
                    val reportLimit=q?.reports
                    Text(if(reportUsed!=null&&reportLimit!=null)"今日举报 $reportUsed/$reportLimit · 剩余 "+(reportLimit-reportUsed).coerceAtLeast(0)
                        else "每日举报上限："+(reportLimit?.toString()?:"未核实"),style=MaterialTheme.typography.labelSmall)
                    for((label,policy) in listOf("内部发信" to q?.senderPolicy,"举报" to q?.reporterPolicy)){
                        if(policy!=null){
                            Text("$label：已确认记录 ${policy.count}"+(if(policy.warning)" · 警告" else "")+(if(policy.until>0)" · 限制至 "+dateLabel(policy.until) else ""),style=MaterialTheme.typography.labelSmall)
                        }
                    }
                    if(q!=null)Text("重置（本地时间）：${dateLabel(q.reset)}",style=MaterialTheme.typography.labelSmall)
                    Text("若曾在发送时退出或锁屏，请先核对发件箱，避免重复发送。",style=MaterialTheme.typography.labelSmall)
                }
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Text(notice,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                    TextButton(onClick={run{refresh()}},enabled=!busy){Text("刷新")}
                }
                if(!writesEnabled)Text("当前只读",style=MaterialTheme.typography.labelSmall)
                key(tab){
                    if((tab=="inbox"||tab=="sent")&&detail==null){
                        LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            item {
                                AccountBoxPicker(boxes,selected,{selected=it;run{loadPage()}},!busy&&!hasDraft)
                                if(hasDraft)Text("已有草稿，返回写信可编辑或切换发件邮箱。",style=MaterialTheme.typography.labelSmall)
                            }
                            if(pageLoaded&&page.isEmpty())item { Text("暂无内部邮件") }
                            items(page,key={it.id}){mail->
                                Card(onClick={run{
                                    val box=boxes.firstOrNull{it.id==selected}?:return@run
                                    val data=json("mailbox_id" to box.id,"direction" to tab,"id" to mail.id)
                                    val message=NativeAccountInternalProtocol.mail(api("read",data),true)
                                        ?:throw IllegalStateException("正文响应无效")
                                    if(message.id!=mail.id||(if(tab=="inbox")message.to else message.from)!=box.address)
                                        throw IllegalStateException("正文归属不符")
                                    reportReason="spam"
                                    detail=message
                                }},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                        Text(if(tab=="inbox")mail.from else mail.to,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelMedium)
                                        Text(mail.subject,maxLines=2,overflow=TextOverflow.Ellipsis)
                                        Text(dateLabel(mail.created),style=MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            if(cursor!=null)item {
                                OutlinedButton(enabled=!busy,onClick={run{loadPage(true)}},modifier=Modifier.fillMaxWidth()){Text("加载更多")}
                            }
                        }
                    }else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        when(tab){
                            "inbox","sent"->{
                                val m=detail
                                if(m!=null){
                                    TextButton(onClick={detail=null},enabled=!busy){Text("返回列表")}
                                    Text(m.subject,style=MaterialTheme.typography.titleLarge)
                                    Text("${m.from} → ${m.to}\n${dateLabel(m.created)}",style=MaterialTheme.typography.bodySmall)
                                    if(m.intro.isNotBlank())Text("发件人简介：${m.intro}",style=MaterialTheme.typography.bodySmall)
                                    HorizontalDivider()
                                    Text(m.body?:"",style=MaterialTheme.typography.bodyLarge)
                                    if(writesEnabled)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                        OutlinedButton(enabled=!busy,onClick={startDraft(InternalDraft(if(tab=="inbox")m.from else m.to,("Re: "+m.subject).take(200),""))}){Text("回复")}
                                        OutlinedButton(enabled=!busy,onClick={startDraft(InternalDraft("",("Fwd: "+m.subject).take(200),("转发自 "+m.from+"\n"+(m.body?:"")).take(5000)))}){Text("转发")}
                                    }
                                    if(writesEnabled&&tab=="inbox"){
                                        OutlinedButton(enabled=!busy,onClick={ask("accept",json("message_id" to m.id),"允许此账户联系？")}){Text("接受联系")}
                                        OutlinedButton(enabled=!busy,onClick={ask("block",json("message_id" to m.id),"拉黑此账户及其邮箱？")}){Text("拉黑")}
                                        Text("举报原因 · 仅有充分证据时自动处理",style=MaterialTheme.typography.titleSmall)
                                        Text("举报已记录不代表违规成立；拉黑可立即限制联系。",style=MaterialTheme.typography.bodySmall)
                                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                            listOf("spam" to "垃圾邮件","harassment" to "骚扰","fraud" to "欺诈","other" to "其他").forEach{(v,label)->
                                                FilterChip(selected=reportReason==v,onClick={reportReason=v},label={Text(label)},enabled=!busy)
                                            }
                                        }
                                        OutlinedButton(enabled=!busy&&quota?.reports!=0,onClick={ask("report",json("message_id" to m.id,"reason" to reportReason),"仅举报真实违规内容，确认？")}){Text("举报")}
                                        if(quota?.reports==0)Text("服务器当前限制举报。",style=MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            "compose"->{
                                AccountBoxPicker(boxes,selected,{selected=it;senderReconfirmation=false},!busy&&pendingSend==null&&writesEnabled)
                                 if(senderReconfirmation)Text("草稿原发件邮箱已变更或不可用，请重新选择。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                                val edit=!busy&&pendingSend==null&&writesEnabled
                                OutlinedTextField(target,{target=it.take(254)},label={Text("内部收件地址")},singleLine=true,enabled=edit,modifier=Modifier.fillMaxWidth())
                                OutlinedTextField(subject,{subject=it.take(200)},label={Text("主题")},singleLine=true,enabled=edit,modifier=Modifier.fillMaxWidth())
                                OutlinedTextField(body,{body=it.take(5000)},label={Text("正文（纯文本）")},minLines=4,maxLines=10,enabled=edit,modifier=Modifier.fillMaxWidth())
                                Button(enabled=writesEnabled&&!busy&&!senderReconfirmation&&(pendingSend!=null||(q!=null&&q.used<q.limit&&q.minute<1&&active!=null&&NativeAccountInternalProtocol.address(target.trim())!=null&&subject.isNotBlank()&&body.isNotBlank())),onClick={send()},modifier=Modifier.fillMaxWidth()){Text(if(pendingSend!=null)"重试同一请求" else "核实并发送")}
                                if(pendingSend==null&&q==null)Text("额度尚未核实，刷新成功后才能发送。",style=MaterialTheme.typography.labelSmall)
                                if(pendingSend!=null){
                                    Text("尚未确认原请求，已锁定内容；重试保持原请求ID。",color=MaterialTheme.colorScheme.error)
                                    TextButton(enabled=!busy,onClick={discard=true}){Text("放弃重试并核对发件箱")}
                                }
                            }
                            "friends"->{
                                if(friendLoaded){
                                    val canEdit=!busy&&writesEnabled
                                    val saved=savedDiscovery
                                    val unchanged=saved!=null&&saved.enabled==discover&&saved.mailbox==friendBox&&saved.topics==topics&&saved.gender==gender
                                    val canMatch=canEdit&&discover&&unchanged&&boxes.any{it.id==friendBox}
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                                        Text(if(saved?.enabled==true)"好友发现 · 已开启" else "好友发现 · 未开启",style=MaterialTheme.typography.titleSmall)
                                        TextButton(enabled=!busy,onClick={friendConfigExpanded=!friendConfigExpanded}){Text(if(friendConfigExpanded)"收起设置" else "发现设置")}
                                    }
                                    if(friendConfigExpanded){
                                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                        Checkbox(checked=discover,onCheckedChange={discover=it;acknowledged=false;match=null},enabled=canEdit,modifier=Modifier.testTag("friend_discover"))
                                        Text("自愿参与好友发现")
                                    }
                                    AccountBoxPicker(boxes,friendBox,{friendBox=it;acknowledged=false;match=null},canEdit)
                                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                        NativeAccountInternalProtocol.genders.forEach{(v,label)->FilterChip(selected=gender==v,onClick={gender=v;acknowledged=false;match=null},label={Text(label)},enabled=canEdit)}
                                    }
                                    NativeAccountInternalProtocol.topics.forEachIndexed{i,label->
                                        Row{Checkbox(checked=(topics and (1 shl i))!=0,onCheckedChange={topics=if(it)topics or (1 shl i) else topics and (1 shl i).inv();acknowledged=false;match=null},enabled=canEdit,modifier=Modifier.testTag("friend_topic_$i"));Text(label)}
                                    }
                                    Row{Checkbox(checked=acknowledged,onCheckedChange={acknowledged=it},enabled=canEdit&&discover);Text("同意向匹配用户展示昵称、简介与自填信息；双方接受后才展示所选邮箱。",modifier=Modifier.weight(1f))}
                                    Button(enabled=canEdit&&(!discover||(acknowledged&&friendBox.isNotEmpty())),onClick={ask("friends-save",json("enabled" to discover,"mailbox_id" to friendBox,"topics" to topics,"gender" to gender,"acknowledged" to acknowledged),"保存好友发现设置")},modifier=Modifier.fillMaxWidth()){Text("核实并保存")}
                                    }
                                    if(discover&&!unchanged)Text("发现设置尚未保存，保存后才能匹配。",style=MaterialTheme.typography.labelSmall)
                                    if(discover&&boxes.none{it.id==friendBox})Text("请选择有效邮箱。",style=MaterialTheme.typography.labelSmall)
                                    OutlinedButton(enabled=canMatch,onClick={ask("friends-match",JSONObject(),"获取一次匹配预览（占用匹配次数）")},modifier=Modifier.fillMaxWidth()){Text("匹配好友")}
                                    Text("规则：每天最多5次匹配预览、3次好友申请；好友与待处理申请合计最多12项。剩余次数以服务器为准。",style=MaterialTheme.typography.labelSmall)
                                    match?.takeIf{canMatch}?.let{f->
                                        Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(f.name,style=MaterialTheme.typography.titleMedium);Text(NativeAccountInternalProtocol.genders[f.gender]?:"未公开");Text(NativeAccountInternalProtocol.topics.filterIndexed{i,_->(f.topics and (1 shl i))!=0}.joinToString(" · "));Text(f.bio);Button(enabled=canEdit,onClick={friendAction("friends-request",f,"发送好友申请？")}){Text("申请好友")}}}
                                    }
                                    HorizontalDivider();Text("好友与申请",style=MaterialTheme.typography.titleMedium)
                                    if(friends.isEmpty())Text("暂无好友或申请")
                                    friends.forEach{f->
                                        Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                            Text(f.name,style=MaterialTheme.typography.titleMedium)
                                            Text(if(f.state=="accepted")"已互相接受" else if(f.incoming==true)"收到申请" else "等待对方同意")
                                            if(f.bio.isNotBlank())Text(f.bio)
                                            f.address?.let{addr->Text(addr);TextButton(enabled=canEdit,onClick={startDraft(InternalDraft(addr,"",""))}){Text("写信")}}
                                            if(f.state=="pending"&&f.incoming==true){
                                                Row{TextButton(enabled=canEdit,onClick={friendAction("friends-respond",f,"同意后双方可查看所选邮箱，确定？",true)}){Text("同意")}
                                                    TextButton(enabled=canEdit,onClick={friendAction("friends-respond",f,"拒绝好友申请？",false)}){Text("拒绝")}}
                                            }else TextButton(enabled=canEdit,onClick={friendAction("friends-remove",f,"移除好友或撤回申请？")}){Text(if(f.state=="accepted")"移除好友" else "撤回申请")}
                                            TextButton(enabled=canEdit,onClick={friendAction("friends-block",f,"拉黑此账号及所有邮箱？")}){Text("拉黑")}
                                        }}
                                    }
                                }else Text("请先刷新好友设置")
                            }
                            "settings"->{
                                if(profileLoaded){
                                    val canEdit=!busy&&writesEnabled
                                    OutlinedTextField(name,{name=it.take(32)},label={Text("昵称")},enabled=canEdit,modifier=Modifier.fillMaxWidth())
                                    OutlinedTextField(bio,{bio=it.take(160)},label={Text("简介")},enabled=canEdit,modifier=Modifier.fillMaxWidth())
                                    Row{Checkbox(strangers,{strangers=it},enabled=canEdit);Text("允许陌生账户首次联系")}
                                    Row{Checkbox(share,{share=it},enabled=canEdit);Text("向收件人分享简介")}
                                    Button(enabled=canEdit,onClick={ask("profile-save",json("nickname" to name,"bio" to bio,"allow_strangers" to strangers,"share_intro" to share),"保存简介及联系偏好")},modifier=Modifier.fillMaxWidth()){Text("核实并保存")}
                                    if(quota?.appealsEnabled==true){
                                        HorizontalDivider()
                                        TextButton(enabled=!busy,onClick={
                                            appealsExpanded=!appealsExpanded
                                            if(appealsExpanded)run{loadAppeals()}
                                            else {appealCase=null;appealStatement="";appealPage=null;appealNext=null}
                                        }){Text(if(appealsExpanded)"收起处罚与申诉" else "处罚与申诉")}
                                        if(appealsExpanded){
                                            TextButton(enabled=!busy,onClick={run{loadAppeals()}}){Text("刷新申诉记录")}
                                            val cases=appealPage
                                            if(cases==null)Text(if(busy)"正在核实…" else "申诉回执尚未核实")
                                            else if(cases.isEmpty())Text("暂无处罚记录")
                                            cases.orEmpty().forEach{c->
                                                Card(Modifier.fillMaxWidth()){Column(Modifier.padding(10.dp)){
                                                    Text((if(c.reason=="internal_abuse")"内部邮件滥用" else "已确认恶意举报")+" · "+dateLabel(c.decidedAt))
                                                    val state=c.appeal
                                                    if(state!=null)Text(when(state.outcome){
                                                        "already_corrected"->"原裁决此前已纠正"
                                                        "inconsistent_auto_evidence"->"已因原证据不一致纠正"
                                                        "review_error"->"授权审核确认原裁决有误"
                                                        "review_insufficient"->"证据不足，维持原裁决"
                                                        else->"等待私密复核"
                                                    },style=MaterialTheme.typography.labelSmall)
                                                    else if(c.correctedAt!=null)Text("原裁决已纠正")
                                                    else if(c.eligible&&writesEnabled)TextButton(enabled=!busy,onClick={
                                                        appealCase=c.id;appealStatement=""
                                                    }){Text("申诉此案")}
                                                }}
                                            }
                                            if(appealNext!=null)TextButton(enabled=!busy,onClick={run{loadAppeals(true)}}){Text("更多申诉记录")}
                                            appealCase?.let{caseId->
                                                OutlinedTextField(appealStatement,{appealStatement=it.take(1000)},
                                                    label={Text("私人申诉说明")},enabled=canEdit,modifier=Modifier.fillMaxWidth())
                                                Row{
                                                    Button(enabled=canEdit&&appealStatement.trim().length>=10,onClick={
                                                        ask("appeal-submit",json("case_id" to caseId,"statement" to appealStatement.trim()),"核实后私密提交此案申诉")
                                                    }){Text("提交申诉")}
                                                    TextButton(enabled=!busy,onClick={appealCase=null;appealStatement=""}){Text("取消")}
                                                }
                                            }
                                        }
                                    }
                                    HorizontalDivider();Text("拉黑管理",style=MaterialTheme.typography.titleMedium)
                                    if(blocks.isEmpty())Text("尚未拉黑账户")
                                    blocks.forEach{b->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("账户 · "+dateLabel(b.created));TextButton(enabled=canEdit,onClick={ask("unblock",json("block_id" to b.id),"解除拉黑？")}){Text("解除")}}}
                                }else Text("请先刷新账号设置")
                            }
                        }
                    }
                }
            }
        }
    }
    action?.let{a->
        AlertDialog(onDismissRequest={action=null;password="";totp=""},properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
            title={Text("账户二次验证")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(a.title)
                Text("按当前账号安全设置输入密码或动态验证码。凭据不保存。",style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(password,{password=it.take(256)},label={Text("密码")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                OutlinedTextField(totp,{totp=it.filter{c->c in '0'..'9'}.take(6)},label={Text("动态验证码")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
            }},confirmButton={TextButton(enabled=!busy&&(password.isNotEmpty()||totp.length==6),onClick={
                val pwd=password;val otp=totp
                password="";totp="";action=null
                if(!isCurrent()||!writesEnabled||a.op=="send"&&senderReconfirmation)return@TextButton
                if(a.op=="send")pendingSend=a.data
                run {
                    val r=api(a.op,a.data,pwd,otp)
                    if(!NativeAccountInternalProtocol.receipt(a.op,r))throw IllegalStateException("回执不完整，未认定操作成功")
                    if(a.op=="appeal-submit"&&r.optJSONObject("case")?.optString("case_id")!=a.data.optString("case_id"))
                        throw IllegalStateException("申诉回执案件编号不一致，请刷新核对")
                    val confirmed=if(a.op=="report")NativeAccountInternalProtocol.reportFeedback(r)
                        ?:throw IllegalStateException("举报回执未确认") else "已收到服务器确认"
                    notice=confirmed
                    try{
                    when(a.op){
                        "send"->{pendingSend=null;senderReconfirmation=false;target="";subject="";body="";tab="sent";detail=null;page=emptyList();cursor=null;refresh()}
                        "friends-match"->{match=r.optJSONObject("match")?.let{NativeAccountInternalProtocol.friend(it,false)};if(match==null)notice="无可用匹配或额度已满"}
                        "friends-save","friends-request","friends-respond","friends-remove","friends-block"->loadFriends()
                        "profile-save","unblock"->loadSettings()
                        "accept","block"->updateQuota()
                        "report"->updateQuota()
                        "appeal-submit"->{appealCase=null;appealStatement="";loadAppeals();updateQuota()}
                    }
                    }catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(_:Exception){
                        if(isCurrent())notice=confirmed+"；后续状态刷新未确认，请刷新列表，不要重复操作。"
                    }
                }
            }){Text("确认")}},dismissButton={TextButton(onClick={action=null;password="";totp=""}){Text("取消")}})
    }
    replacementDraft?.let{next->AlertDialog(onDismissRequest={replacementDraft=null},
        properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        title={Text("替换现有草稿？")},text={Text("继续将替换尚未发送的内容。可以保留原草稿并返回编辑。")},
        confirmButton={TextButton(onClick={replacementDraft=null;applyDraft(next)}){Text("替换草稿")}},
        dismissButton={TextButton(onClick={replacementDraft=null;selectTab("compose")}){Text("保留原草稿")}})}
    if(discardDraftClose)AlertDialog(onDismissRequest={discardDraftClose=false},
        title={Text("尚有未发送的草稿")},text={Text("关闭后将丢弃本次草稿。草稿不会写入设备存储。")},
        properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        confirmButton={TextButton(onClick={discardDraftClose=false;onClose()}){Text("丢弃并关闭")}},
        dismissButton={TextButton(onClick={discardDraftClose=false}){Text("继续编辑")}})
    if(discard||discardClose)AlertDialog(onDismissRequest={discard=false;discardClose=false},
        title={Text("原发送结果未确认")},text={Text("放弃重试不会撤回可能已投递的邮件。再次发送新请求前必须核对发件箱。")},
        properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        confirmButton={TextButton(onClick={
            val close=discardClose;discard=false;discardClose=false;pendingSend=null;senderReconfirmation=false;subject="";body="";target=""
            if(close)onClose()else{tab="sent";detail=null;page=emptyList();cursor=null;run{refresh()}}
        }){Text("已了解")}},dismissButton={TextButton(onClick={discard=false;discardClose=false}){Text("保留原请求")}})
}
