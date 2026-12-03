package de.kango99w.orbitadmin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@Composable internal fun NativeTransferAccountCard(client:NativeDeviceClient,stillAuthorized:()->Boolean,onUnauthorized:()->Unit,transferBusy:Boolean=false){
 val device=client.currentId()
 var busy by remember(device){mutableStateOf(false)}
 var deleting by remember(device){mutableStateOf<String?>(null)}
 var confirmation by remember(device){mutableStateOf<OwnedTransfer?>(null)}
 var receipt by remember(device){mutableStateOf("")}
 val scope=rememberCoroutineScope()
 var quota by remember(device){mutableStateOf<TransferQuota?>(null)}
 var owned by remember(device){mutableStateOf<List<OwnedTransfer>?>(null)}
 var expanded by remember(device){mutableStateOf(false)}
 var notice by remember(device){mutableStateOf("")}
 var revision by remember(device){mutableIntStateOf(0)}
 var fetchedAt by remember(device){mutableLongStateOf(0L)}
 var clock by remember(device){mutableLongStateOf(System.currentTimeMillis())}
 LaunchedEffect(device,expanded,transferBusy,revision){
   quota=null;owned=null;fetchedAt=0L;busy=false;notice=""
   if(!expanded||device==null||!stillAuthorized()||deleting!=null)return@LaunchedEffect
   if(transferBusy){notice="传输结束后自动重新查询额度。";return@LaunchedEffect}
   busy=true
   val result=withContext(Dispatchers.IO){
      val q=client.fetch("/api/account/native-device/transfers/quota")
      val o=if(q.status==401||client.currentId()!=device)null else client.fetch("/api/account/native-device/transfers/owned")
      q to o
   }
   busy=false
   if(!stillAuthorized()||client.currentId()!=device)return@LaunchedEffect
   if(result.first.status==401||result.second?.status==401){onUnauthorized();return@LaunchedEffect}
   clock=System.currentTimeMillis()
   quota=if(result.first.status==200)NativeTransferReadPolicy.quota(result.first.value,clock) else null
   owned=if(result.second?.status==200)NativeTransferReadPolicy.owned(result.second?.value,clock) else null
   fetchedAt=android.os.SystemClock.elapsedRealtime()
   if(quota==null||owned==null)notice="部分数据未获服务器核验；未知不等于零。"
 }
 LaunchedEffect(device,expanded,fetchedAt){
   if(!expanded||fetchedAt==0L)return@LaunchedEffect
   while(stillAuthorized()&&client.currentId()==device&&android.os.SystemClock.elapsedRealtime()-fetchedAt in 0 until 120000L){
      clock=System.currentTimeMillis()
      delay(1000L)
   }
   quota=null;owned=null
   notice="文件空间数据已过期，请刷新。"
 }
 val canDisplay=expanded&&!transferBusy&&deleting==null&&stillAuthorized()&&client.currentId()==device&&fetchedAt>0L&&android.os.SystemClock.elapsedRealtime()-fetchedAt in 0 until 120000L
 Card(Modifier.fillMaxWidth()){
    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("账号文件空间",style=MaterialTheme.typography.titleMedium)
        TextButton(enabled=!busy&&deleting==null,onClick={expanded=!expanded}){Text(if(expanded)"收起" else "查看额度和文件")}
        if(expanded){
            if(busy||deleting!=null)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(receipt.isNotBlank()&&stillAuthorized()&&client.currentId()==device)Text(receipt,style=MaterialTheme.typography.bodySmall)
            quota?.takeIf{canDisplay&&clock>=it.checked-120000L&&clock-it.checked<600000L}?.let{q->
                Text("服务共享月余量：${formatTransferBytes(q.sharedRemaining)}")
                Text("共享活跃存储余量：${formatTransferBytes(q.activeRemaining)}")
                Text("个人套餐余量："+(q.accountRemaining?.let(::formatTransferBytes)?:"未核实"))
                Text("单文件上限："+(q.fileLimit?.let(::formatTransferBytes)?:"未核实"))
                Text("以上容量不是同时可用的保证；创建时以服务端实际审批为准。",style=MaterialTheme.typography.labelSmall)
            }
            owned?.takeIf{canDisplay}?.filter{it.expires>clock}?.let{files->
                Text("当前账号文件 · ${files.size}",style=MaterialTheme.typography.titleSmall)
                if(files.isEmpty())Text("无有效文件",style=MaterialTheme.typography.bodySmall)
                files.forEach{f->
                    HorizontalDivider()
                    Text("文件 ${f.id.takeLast(8)} · ${formatTransferBytes(f.size)}",style=MaterialTheme.typography.titleSmall)
                    Text(if(f.status=="ready")"就绪 · 剩余 ${f.downloads} 次下载" else "上传中 · ${f.uploaded}/${f.chunks} 分片",style=MaterialTheme.typography.bodySmall)
                    Text("到期 "+java.time.Instant.ofEpochMilli(f.expires),style=MaterialTheme.typography.labelSmall)
                    TextButton(enabled=!busy&&!transferBusy&&deleting==null,onClick={confirmation=f}){Text("删除服务器文件",color=MaterialTheme.colorScheme.error)}
                }
                Text("仅显示服务端归属元数据；原文件名和分享密钥没有上传，无法从记录重建链接。",style=MaterialTheme.typography.labelSmall)
            }
            if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
            TextButton(enabled=!busy&&!transferBusy&&deleting==null,onClick={revision++}){Text("刷新")}
            confirmation?.let{f->
                AlertDialog(onDismissRequest={confirmation=null},title={Text("删除服务器文件？")},
                    text={Text("文件 "+f.id.takeLast(8)+" 将从服务器删除，原分享链接失效。仅由服务器决定是否返还额度。此操作不可撤销。")},
                    dismissButton={TextButton(onClick={confirmation=null}){Text("取消")}},
                    confirmButton={TextButton(enabled=!transferBusy&&deleting==null&&stillAuthorized()&&client.currentId()==device,onClick={
                        confirmation=null
                        if(!stillAuthorized()||client.currentId()!=device||transferBusy||deleting!=null)return@TextButton
                        deleting=f.id;receipt="正在请求服务器删除并确认结果…"
                        scope.launch{
                            val result=withContext(Dispatchers.IO){client.deleteTransfer(f.id)}
                            if(!stillAuthorized()||client.currentId()!=device)return@launch
                            deleting=null
                            if(result.status==401){receipt="设备授权失效，删除未确认。";onUnauthorized();return@launch}
                            receipt=NativeTransferMutationReceipt.delete(f.id,result)
                            revision++ // authoritative quota and owned list; no optimistic removal
                        }
                    }){Text("确认删除")}})
            }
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
