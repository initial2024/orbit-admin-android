package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

/** Explicit foreground read only. No persistence, polling, browser-cookie fallback or account merge. */
@Composable
internal fun NativeInternalMailStatusPanel(
    deviceId:String?, isCurrent:()->Boolean, fetch:()->NativeDeviceClient.Response,
    operate:(String,JSONObject,String,String)->NativeDeviceClient.Response,
    openFriendsFirst:Boolean=false
) {
    var expanded by remember(deviceId,openFriendsFirst){mutableStateOf(openFriendsFirst)}
    var workspaceOpen by remember(deviceId){mutableStateOf(false)}
    var startTab by remember(deviceId){mutableStateOf("inbox")}
    var detailsExpanded by remember(deviceId){mutableStateOf(false)}
    var refresh by remember(deviceId){mutableIntStateOf(0)}
    var result by remember(deviceId){mutableStateOf<NativeInternalMailStatus?>(null)}
    var loading by remember(deviceId){mutableStateOf(false)}
    var error by remember(deviceId){mutableStateOf("")}
    LaunchedEffect(deviceId,expanded,refresh) {
        result=null;error="";loading=false;detailsExpanded=false
        if(!expanded || deviceId==null || !isCurrent()) return@LaunchedEffect
        loading=true
        val response=try {
            withContext(Dispatchers.IO){fetch()}
        } catch(e:kotlinx.coroutines.CancellationException) {
            throw e
        } catch(_:Exception) {
            if(isCurrent())error="连接暂不可用，请刷新重试；未取得额度。"
            loading=false
            return@LaunchedEffect
        }
        if(!isCurrent()) { loading=false; return@LaunchedEffect }
        loading=false
        result=if(response.status==200) NativeInternalMailStatus.parse(response.value) else null
        error=when {
            result!=null -> ""
            response.status==401 -> "设备授权已失效，请使用原有账号授权流程。"
            response.status==503 || response.status==404 -> "服务器尚未开放原生内部邮件状态，或服务暂不可用。"
            else -> "未收到有效状态回执，未猜测额度。"
        }
    }
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick={if(!workspaceOpen)expanded=!expanded},enabled=!workspaceOpen,modifier=Modifier.fillMaxWidth()){
            Text("内部邮件与好友 · 设备状态 "+if(expanded)"▴" else "▾")
        }
        if(expanded) {
            Text("仅代表当前签名设备绑定的普通账号，不与网页或管理员账号合并。",
                style=MaterialTheme.typography.labelSmall)
            if(deviceId==null) Text("尚未绑定普通账号设备。")
            else if(loading) Text("正在核实服务器状态…")
            else if(!isCurrent()) Text("设备或页面已切换，请重新打开。")
            else {
                val snapshot=result
                if(snapshot!=null) {
                    Text("今日已发送 "+snapshot.dailyUsed+" / 基础额度 "+snapshot.baseDailyLimit)
                    Text("可用内部邮箱："+snapshot.mailboxCount+" · 不消耗 Resend",
                        style=MaterialTheme.typography.bodySmall)
                    Text("基础额度不是实际可用额度。",style=MaterialTheme.typography.labelSmall)
                    TextButton(onClick={detailsExpanded=!detailsExpanded}){
                        Text(if(detailsExpanded)"收起状态详情" else "查看状态详情")
                    }
                    if(detailsExpanded){
                        Text("好友发现："+if(snapshot.discoveryEnabled)"已开启" else "未开启")
                        Text("内部消息可见期 "+snapshot.retentionDays+" 天")
                        Text("额度重置（本地时间）："+DateFormat.getDateTimeInstance().format(Date(snapshot.resetAt)),
                            style=MaterialTheme.typography.bodySmall)
                        Text("核验时间（本地）："+DateFormat.getDateTimeInstance().format(Date(snapshot.observedAt)),
                            style=MaterialTheme.typography.bodySmall)
                    }
                } else if(error.isNotBlank()) Text(error,style=MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick={result=null;refresh++},enabled=deviceId!=null&&!loading&&!workspaceOpen&&isCurrent(),
                modifier=Modifier.fillMaxWidth()){Text("刷新设备状态")}
            OutlinedButton(onClick={startTab="inbox";workspaceOpen=true},enabled=deviceId!=null&&result!=null&&!loading&&!workspaceOpen&&isCurrent(),modifier=Modifier.fillMaxWidth()){Text("打开原生内部邮件与好友")}
            OutlinedButton(onClick={startTab="friends";workspaceOpen=true},enabled=deviceId!=null&&result!=null&&!loading&&!workspaceOpen&&isCurrent(),modifier=Modifier.fillMaxWidth()){Text("进入好友中心")}
            if(result?.writesEnabled==false) Text("当前只读。",style=MaterialTheme.typography.labelSmall)
        }
    }
    if(workspaceOpen&&deviceId!=null&&isCurrent()) {
        NativeAccountInternalWorkspace(isCurrent,operate,writesEnabled=result?.writesEnabled==true,initialTab=startTab){
            workspaceOpen=false
            result=null
            refresh++
        }
    }
}
