package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PrivateContactsDialog(owner:String,store:PrivateContactsStore,stillAuthorized:()->Boolean,
    onDismiss:()->Unit,onPick:(String)->Unit,initialContact:PrivateContact?=null,allowPick:Boolean=true) {
    val epoch=remember(owner){store.epoch()}
    if(!stillAuthorized()||epoch!=store.epoch()){
        LaunchedEffect(owner,epoch){onDismiss()}
        return
    }
    val scope=rememberCoroutineScope()
    var rows by remember(owner){mutableStateOf<List<PrivateContact>?>(null)}
    var busy by remember(owner){mutableStateOf(true)}
    var error by remember(owner){mutableStateOf("")}
    var search by remember(owner){mutableStateOf("")}
    var editing by remember(owner,initialContact){mutableStateOf(initialContact!=null)}
    var original by remember(owner){mutableStateOf<String?>(null)}
    var name by remember(owner,initialContact){mutableStateOf(initialContact?.name.orEmpty())}
    var email by remember(owner,initialContact){mutableStateOf(initialContact?.email.orEmpty())}
    var deleting by remember(owner){mutableStateOf<PrivateContact?>(null)}
    LaunchedEffect(owner,epoch){
        val result=withContext(Dispatchers.IO){store.load(owner,epoch)}
        if(stillAuthorized()&&epoch==store.epoch()){
            rows=result;busy=false
            if(result==null)error="通讯录无法读取；不会覆盖旧数据。"
        }
    }
    fun persist(next:List<PrivateContact>){
        val expected=rows?:return
        if(busy||!stillAuthorized()||epoch!=store.epoch())return
        busy=true;error=""
        scope.launch{
            val (ok,latest)=withContext(Dispatchers.IO){
                val saved=store.save(owner,epoch,next,expected)
                saved to if(saved)next else store.load(owner,epoch)
            }
            if(!stillAuthorized()||epoch!=store.epoch())return@launch
            busy=false
            if(ok){rows=next;editing=false;deleting=null;name="";email="";original=null}
            else {rows=latest;editing=false;deleting=null;name="";email="";original=null;error="通讯录已变化或保存失败；已重新读取，请核对后再操作。"}
        }
    }
    Dialog(onDismissRequest={if(!busy)onDismiss()},properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
      Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("联系人",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                TextButton(enabled=!busy,onClick=onDismiss){Text("返回")}
            }
            Text("仅此管理员可用，不读取系统通讯录，不上传服务器。",style=MaterialTheme.typography.bodySmall)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
            if(deleting!=null){
                Text("删除联系人：${deleting!!.email}？")
                Row{TextButton(enabled=!busy,onClick={persist(rows.orEmpty().filterNot{it.email==deleting!!.email})}){Text("确认删除")}
                    TextButton(onClick={deleting=null}){Text("取消")}}
            }else if(editing){
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(value=name,onValueChange={name=it.take(80)},label={Text("姓名（可选）")},singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(value=email,onValueChange={email=it.take(254)},label={Text("邮箱地址")},singleLine=true,enabled=!busy,
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email,autoCorrectEnabled=false),modifier=Modifier.fillMaxWidth())
                Row{TextButton(enabled=!busy,onClick={
                    val contact=PrivateContactPolicy.normalize(name,email)
                    val rest=rows.orEmpty().filterNot{it.email==original}
                    if(contact==null)error="邮箱格式无效"
                    else if(rest.any{it.email==contact.email})error="此邮箱已存在"
                    else if(rest.size>=PrivateContactPolicy.MAX)error="最多保存100个联系人"
                    else persist((rest+contact).sortedBy{it.name.ifBlank{it.email}.lowercase()})
                }){Text("保存")}
                TextButton(enabled=!busy,onClick={editing=false;original=null;error=""}){Text("取消")}}
                }
            }else{
                OutlinedTextField(value=search,onValueChange={search=it.take(100)},label={Text("搜索姓名或邮箱")},singleLine=true,modifier=Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("${rows?.size ?: 0} / ${PrivateContactPolicy.MAX}",modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                    TextButton(enabled=!busy&&rows!=null&&rows.orEmpty().size<PrivateContactPolicy.MAX,onClick={name="";email="";original=null;editing=true;error=""}){Text("＋ 新增联系人")}
                }
                if(rows?.isEmpty()==true)Text("尚无联系人，添加后可直接选入收件人。")
                else if(rows!=null&&search.isNotBlank()&&rows.orEmpty().none{it.name.contains(search,true)||it.email.contains(search,true)})Text("未找到匹配联系人。",style=MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.fillMaxWidth().weight(1f)){
                    items(rows.orEmpty().filter{it.name.contains(search,true)||it.email.contains(search,true)},key={it.email}){contact->
                        Column(Modifier.fillMaxWidth().padding(vertical=4.dp)){
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                Surface(shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.secondaryContainer,modifier=Modifier.size(36.dp)){
                                    Box(contentAlignment=Alignment.Center){Text(contact.name.ifBlank{contact.email}.take(1).uppercase(),style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.onSecondaryContainer)}
                                }
                                Column(Modifier.weight(1f)){
                                    Text(contact.name.ifBlank{contact.email},style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    if(contact.name.isNotBlank())Text(contact.email,style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                                var actionsExpanded by remember(contact.email){mutableStateOf(false)}
                                Box {
                                    TextButton(enabled=!busy,onClick={actionsExpanded=true}){Text("更多")}
                                    DropdownMenu(expanded=actionsExpanded,onDismissRequest={actionsExpanded=false}){
                                        if(allowPick)DropdownMenuItem(text={Text("选为收件人")},onClick={actionsExpanded=false;if(stillAuthorized()&&epoch==store.epoch())onPick(contact.email)})
                                        DropdownMenuItem(text={Text("编辑")},onClick={actionsExpanded=false;original=contact.email;name=contact.name;email=contact.email;editing=true;error=""})
                                        DropdownMenuItem(text={Text("删除",color=MaterialTheme.colorScheme.error)},onClick={actionsExpanded=false;deleting=contact})
                                    }
                                }
                            }
                            if(allowPick)TextButton(enabled=!busy,onClick={if(stillAuthorized()&&epoch==store.epoch())onPick(contact.email)}){Text("选择联系人")}
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
      }
    }
}
