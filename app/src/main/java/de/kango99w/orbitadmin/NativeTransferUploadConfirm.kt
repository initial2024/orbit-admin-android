package de.kango99w.orbitadmin
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable internal fun NativeTransferUploadConfirm(enabled:Boolean,files:List<NativeSelectedFile>,onConfirm:(Int,Int,String,String)->Unit){
 var open by remember(files,enabled){mutableStateOf(false)}
 var ttl by remember{mutableIntStateOf(30)}
 var downloads by remember{mutableIntStateOf(1)}
 var password by remember(files,enabled){mutableStateOf("")}
 var totp by remember(files,enabled){mutableStateOf("")}
 val valid=files.isNotEmpty()&&files.size<=10&&files.all{it.sizeBytes in 1..NativeLargeDropUploader.MAX}&&files.sumOf{it.sizeBytes}<=NativeLargeDropUploader.MAX
 fun dismiss(){password="";totp="";open=false}
 Button(enabled=enabled&&valid,onClick={open=true},modifier=Modifier.fillMaxWidth()){Text("加密上传 · ${files.size} 个文件")}
 if(!valid)Text("文件大小必须已知，合计最多100 MiB。",style=MaterialTheme.typography.bodySmall)
 LaunchedEffect(enabled,files){if(!enabled||!valid)dismiss()}
 if(open&&enabled&&valid)AlertDialog(onDismissRequest={dismiss()},title={Text("确认加密上传")},
 text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text("共 ${files.size} 个文件 · ${files.sumOf{it.sizeBytes}} B。创建后占用服务器额度。")
    Text("有效期：$ttl 分钟")
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
        listOf(10,30,60).forEach{v->FilterChip(selected=ttl==v,onClick={ttl=v},label={Text("$v 分")})}
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        TextButton(enabled=downloads>1,onClick={downloads--}){Text("−")}
        Text("下载 $downloads 次")
        TextButton(enabled=downloads<10,onClick={downloads++}){Text("＋")}
    }
    Text("启用两步验证的账号填写动态码，否则填写密码。")
    OutlinedTextField(password,{password=it.take(256)},label={Text("当前账号密码")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false))
    OutlinedTextField(totp,{totp=it.filter{c->c in '0'..'9'}.take(6)},label={Text("动态码（如已启用）")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
 }},confirmButton={TextButton(enabled=enabled&&valid&&(password.isNotBlank()||totp.length==6),onClick={val p=password;val t=totp;dismiss();onConfirm(ttl,downloads,p,t)}){Text("确认上传")}},dismissButton={TextButton(onClick={dismiss()}){Text("取消")}})
}
