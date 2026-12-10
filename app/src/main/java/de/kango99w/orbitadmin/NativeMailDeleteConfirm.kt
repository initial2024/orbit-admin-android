package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable internal fun NativeMailDeleteConfirm(
    enabled:Boolean,label:String,mailbox:Boolean,compact:Boolean=false,onConfirm:(String,String)->Unit
) {
    var open by remember(label,enabled){mutableStateOf(false)}
    var password by remember(label,enabled){mutableStateOf("")}
    var totp by remember(label,enabled){mutableStateOf("")}
    fun dismiss(){open=false;password="";totp=""}
    TextButton(enabled=enabled,onClick={open=true}){Text(if(compact)"删除" else if(mailbox)"删除邮箱" else "删除邮件",color=MaterialTheme.colorScheme.error)}
    if(open&&enabled)AlertDialog(onDismissRequest={dismiss()},title={Text(if(mailbox)"永久删除邮箱？" else "永久删除邮件？")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(label)
            Text(if(mailbox)"此邮箱和已有邮件将被清理，原收件地址可能失效；不会注销 Orbit 登录账号。" else "只删除所选邮件，不删除邮箱。此操作不可撤销。")
            Text("启用两步验证的账号填写动态码，否则填写当前账号密码。")
            OutlinedTextField(password,{password=it.take(256)},label={Text("当前账号密码")},singleLine=true,
                visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false))
            OutlinedTextField(totp,{totp=it.filter{c->c in '0'..'9'}.take(6)},label={Text("动态码（如已启用）")},singleLine=true,
                visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
        }},
        confirmButton={TextButton(enabled=enabled&&(password.isNotBlank()||totp.length==6),onClick={
            val p=password;val t=totp;dismiss();onConfirm(p,t)
        }){Text("确认删除")}},dismissButton={TextButton(onClick={dismiss()}){Text("取消")}})
}
