package de.kango99w.orbitadmin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun NativeTransferAccountCard(client:NativeDeviceClient,stillAuthorized:()->Boolean,onUnauthorized:()->Unit){
 val scope=rememberCoroutineScope()
 val device=client.currentId()
 var busy by remember(device){mutableStateOf(false)}
 var quota by remember(device){mutableStateOf<TransferQuota?>(null)}
 var owned by remember(device){mutableStateOf<List<OwnedTransfer>?>(null)}
 var expanded by remember(device){mutableStateOf(false)}
 var notice by remember(device){mutableStateOf("")}
 fun query(){
   if(busy||device==null||!stillAuthorized())return
   busy=true;quota=null;owned=null;notice=""
   scope.launch{
      val result=withContext(Dispatchers.IO){
         val q=client.fetch("/api/account/native-device/transfers/quota")
         val o=if(q.status==401)null else client.fetch("/api/account/native-device/transfers/owned")
         q to o
      }
      if(!stillAuthorized()||client.currentId()!=device)return@launch
      busy=false
      if(result.first.status==401||result.second?.status==401){onUnauthorized();return@launch}
      quota=if(result.first.status==200)NativeTransferReadPolicy.quota(result.first.value) else null
      owned=if(result.second?.status==200)NativeTransferReadPolicy.owned(result.second?.value) else null
      if(quota==null||owned==null)notice="部分数据未获服务器核验；未知不等于零。"
   }
 }
 Card(Modifier.fillMaxWidth()){
    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("账号文件空间",style=MaterialTheme.typography.titleMedium)
        TextButton(enabled=!busy,onClick={expanded=!expanded;if(expanded&&quota==null&&owned==null)query()}){Text(if(expanded)"收起" else "查看额度和文件")}
        if(expanded){
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            quota?.let{q->
                Text("服务共享月余量：${formatTransferBytes(q.sharedRemaining)}")
                Text("共享活跃存储余量：${formatTransferBytes(q.activeRemaining)}")
                Text("个人套餐余量："+(q.accountRemaining?.let(::formatTransferBytes)?:"未核实"))
                Text("单文件上限："+(q.fileLimit?.let(::formatTransferBytes)?:"未核实"))
                Text("以上容量不是同时可用的保证；创建时以服务端实际审批为准。",style=MaterialTheme.typography.labelSmall)
            }
            owned?.let{files->
                Text("当前账号文件 · ${files.size}",style=MaterialTheme.typography.titleSmall)
                if(files.isEmpty())Text("无有效文件",style=MaterialTheme.typography.bodySmall)
                files.forEach{f->
                    HorizontalDivider()
                    Text("文件 ${f.id.takeLast(8)} · ${formatTransferBytes(f.size)}",style=MaterialTheme.typography.titleSmall)
                    Text(if(f.status=="ready")"就绪 · 剩余 ${f.downloads} 次下载" else "上传中 · ${f.uploaded}/${f.chunks} 分片",style=MaterialTheme.typography.bodySmall)
                    Text("到期 "+java.time.Instant.ofEpochMilli(f.expires),style=MaterialTheme.typography.labelSmall)
                }
                Text("仅显示服务端归属元数据；原文件名和分享密钥没有上传，无法从记录重建链接。",style=MaterialTheme.typography.labelSmall)
            }
            if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
            TextButton(enabled=!busy,onClick={query()}){Text("刷新")}
        }
    }
 }
}
private fun formatTransferBytes(n:Long):String=when{
 n>=1073741824L->String.format(java.util.Locale.ROOT,"%.2f GiB",n/1073741824.0)
 n>=1048576L->String.format(java.util.Locale.ROOT,"%.2f MiB",n/1048576.0)
 n>=1024L->String.format(java.util.Locale.ROOT,"%.2f KiB",n/1024.0)
 else->"$n B"
}
