package de.kango99w.orbitadmin
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun PrivateSentDialog(owner:String,store:PrivateSentStore,stillAuthorized:()->Boolean,
 onDismiss:()->Unit,onCancel:(String)->Unit) {
    val epoch=remember(owner){store.epoch()}
    if(!stillAuthorized()||epoch!=store.epoch()){
        LaunchedEffect(owner,epoch){onDismiss()}
        return
    }
    var rows by remember(owner){mutableStateOf<List<PrivateSentReceipt>?>(null)}
    var loading by remember(owner){mutableStateOf(true)}
    var search by remember(owner){mutableStateOf("")}
    var filter by remember(owner){mutableStateOf(0)}
    var cancel by remember(owner){mutableStateOf<PrivateSentReceipt?>(null)}
    LaunchedEffect(owner,epoch){
        val result=withContext(Dispatchers.IO){store.load(owner,epoch)}
        if(stillAuthorized()&&epoch==store.epoch()){rows=result;loading=false}
    }
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
        Surface(modifier=Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("外部发信记录",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                TextButton(onClick=onDismiss){Text("返回")}
            }
            HorizontalDivider()
            Text("外部发信 · 最多100条服务商接受凭证，不代表送达。不包含 Orbit 内部邮件。",style=MaterialTheme.typography.bodySmall)
            if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
            else if(rows==null)Text("记录无法读取，不会覆盖旧记录。",color=MaterialTheme.colorScheme.error)
            else {
                OutlinedTextField(value=search,onValueChange={search=it.take(100)},label={Text("搜索主题或收件人")},singleLine=true,modifier=Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    listOf("全部","定时","已取消").forEachIndexed{i,label->FilterChip(selected=filter==i,onClick={filter=i},label={Text(label)})}
                }
                val filtered=rows.orEmpty().filter{(it.subject.contains(search,true)||it.to.contains(search,true)||it.from.contains(search,true)) && (filter==0 || (filter==1 && it.scheduledAt.isNotBlank()&&!it.canceled) || (filter==2&&it.canceled))}
                Text("匹配 ${filtered.size} / ${rows.orEmpty().size}",style=MaterialTheme.typography.labelSmall)
                if(filtered.isEmpty())Text(if(rows.orEmpty().isEmpty())"尚无本机提交记录" else "无匹配记录")
                LazyColumn(Modifier.fillMaxWidth().weight(1f)){
                    items(filtered,key={it.id}){r->
                        Column(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text(r.subject,style=MaterialTheme.typography.titleSmall,maxLines=2)
                            Text("至："+r.to,style=MaterialTheme.typography.bodySmall,maxLines=3)
                            Text("从："+r.from,style=MaterialTheme.typography.labelSmall)
                            Text(java.time.Instant.ofEpochMilli(r.acceptedAt).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss z")),style=MaterialTheme.typography.labelSmall)
                            Text(if(r.canceled)"服务器已确认取消" else if(r.scheduledAt.isNotBlank())"定时已接受："+r.scheduledAt else "服务商已接受",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                            val future=try{java.time.Instant.parse(r.scheduledAt).toEpochMilli()>System.currentTimeMillis()}catch(_:Exception){false}
                            if(future&&!r.canceled)TextButton(onClick={cancel=r}){Text("取消定时")}
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
        }
    }
    cancel?.let{r->AlertDialog(onDismissRequest={cancel=null},title={Text("取消定时发送？")},text={Text(r.subject)},
        confirmButton={TextButton(onClick={cancel=null;if(stillAuthorized()&&epoch==store.epoch())onCancel(r.id)}){Text("确认取消")}},
        dismissButton={TextButton(onClick={cancel=null}){Text("返回")}})}
}
