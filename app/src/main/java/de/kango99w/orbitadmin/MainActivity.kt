package de.kango99w.orbitadmin

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.os.Build
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Context
import android.content.pm.PackageManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebStorage
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.UUID
import android.util.Base64
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicLong
import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.net.http.SslError
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebMessageCompat
import com.google.firebase.messaging.FirebaseMessaging

/**
 * Local device authentication gates visibility. The existing website, and only the
 * existing website, issues admin sessions and enforces its password and TOTP policies.
 */
class MainActivity : FragmentActivity() {
    private val authenticators =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    private var unlocked by mutableStateOf(false)
    // Post-biometric app destination picker. This is presentation state only,
    // never a mail/admin authorization grant.
    private var showProductChooser by mutableStateOf(true)

    private var showRepi by mutableStateOf(false)
    private var repiNotice by mutableStateOf("")
    private var repiReports by mutableStateOf<List<RepiReport>>(emptyList())
    private var repiPaperRuns by mutableStateOf<List<RepiPaperRun>>(emptyList())
    private var repiPaperControl by mutableStateOf(RepiPaperControl())
    private var repiImportedCheckpoints by mutableStateOf<List<RepiPaperCheckpoint>>(emptyList())
    private val repiCheckpointEpoch=AtomicLong()
    private fun dismissRepiCheckpoint(){
        repiCheckpointEpoch.incrementAndGet()
        repiImportedCheckpoints=emptyList()
    }
    private fun restoreRepiCheckpoint(checkpoint:RepiPaperCheckpoint){
        if(!unlocked||!showRepi||repiPrivatePanel||checkpoint !in repiImportedCheckpoints)return
        runCatching{repiPaperControl.restore(checkpoint)}.onSuccess{
            repiPaperControl=it;dismissRepiCheckpoint();repiNotice="已恢复模拟参数；未继承审核结果"
        }.onFailure{repiNotice="无法恢复：回退点无效或版本已达上限"}
    }
    private val repiCheckpointPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val safe=pickerPending&&pickerReturnAllowed()
        pickerPending=false;pickerLaunchedAtMs=0L;documentPickerOutstanding=false
        if(!safe||!unlocked||!showRepi){lock();return@registerForActivityResult}
        updateRepiCapture()
        if(uri==null||uri.scheme!="content")return@registerForActivityResult
        val epoch=repiCheckpointEpoch.incrementAndGet()
        repiIo.execute{
            val parsed=runCatching{
                val bytes=ByteArrayOutputStream()
                contentResolver.openInputStream(uri)?.use{input->
                    val buf=ByteArray(8192)
                    while(true){
                        check(epoch==repiCheckpointEpoch.get())
                        val n=input.read(buf);if(n<0)break
                        require(bytes.size()+n<=768*1024);bytes.write(buf,0,n)
                    }
                }?:throw java.io.IOException("NO_INPUT")
                RepiPaperCheckpointParser.parse(bytes.toByteArray().toString(Charsets.UTF_8))
            }.getOrNull()
            runOnUiThread{
                if(unlocked&&showRepi&&!repiPrivatePanel&&epoch==repiCheckpointEpoch.get()){
                    repiImportedCheckpoints=parsed.orEmpty()
                    repiNotice=if(parsed!=null)"已读取回退点，请确认恢复参数" else "回退点文件无效"
                }
            }
        }
    }
    private fun importRepiCheckpoint(){
        if(!unlocked||!showRepi||repiPrivatePanel||pickerPending||documentPickerOutstanding)return
        dismissRepiCheckpoint()
        pickerPending=true;documentPickerOutstanding=true;pickerLaunchedAtMs=SystemClock.elapsedRealtime()
        updateRepiCapture()
        try{repiCheckpointPicker.launch(arrayOf("application/json","text/plain","application/octet-stream"))}
        catch(_:Exception){pickerPending=false;documentPickerOutstanding=false;pickerLaunchedAtMs=0L;repiNotice="无法打开回退点文件";updateRepiCapture()}
    }
    private fun reviewRepiPaper(run:RepiPaperRun){
        if(!unlocked||!showRepi||repiPrivatePanel||run !in repiPaperRuns)return
        runCatching{repiPaperControl.review(run)}.onSuccess{repiPaperControl=it;repiNotice="模拟候选评估完成"}.onFailure{repiNotice="候选评估被拒绝：样本不足、重复数据或版本不一致"}
    }
    private fun promoteRepiPaper(){
        if(!unlocked||!showRepi||repiPrivatePanel)return
        runCatching{repiPaperControl.promote()}.onSuccess{repiPaperControl=it;repiNotice="已切换模拟策略；保留原版本"}.onFailure{repiNotice="候选尚未通过门禁或已失效"}
    }
    private fun rollbackRepiPaper(id:Int){
        if(!unlocked||!showRepi||repiPrivatePanel)return
        runCatching{repiPaperControl.rollback(id)}.onSuccess{repiPaperControl=it;repiNotice="已创建回退版本；历史结果未改写"}.onFailure{repiNotice="回退不可用或版本上限已达"}
    }
    private var repiPendingExport:String?=null
    private val repiExportEpoch=AtomicLong()
    private fun recordRepiPaper(run:RepiPaperRun){
        if(!unlocked||!showRepi||repiPrivatePanel)return
        repiPaperRuns=(listOf(run)+repiPaperRuns).take(6)
        if(run.bars.size>=60&&run.revision==repiPaperControl.active.id&&repiPaperControl.reviews.size<12&&repiPaperControl.reviews.none{it.dataId==run.dataId})
            reviewRepiPaper(run)
    }
    private fun clearRepiPaper(){
        repiExportEpoch.incrementAndGet()
        repiPendingExport=null
        repiPaperRuns=emptyList()
    }
    private val repiExportPicker=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        val payload=repiPendingExport
        repiPendingExport=null
        val safe=pickerPending&&pickerReturnAllowed()
        pickerPending=false;pickerLaunchedAtMs=0L;documentPickerOutstanding=false
        if(!safe||!unlocked||!showRepi){lock();return@registerForActivityResult}
        updateRepiCapture()
        if(uri==null||uri.scheme!="content"||payload==null)return@registerForActivityResult
        val generation=repiExportEpoch.incrementAndGet()
        repiIo.execute{
            val bytes=payload.toByteArray(Charsets.UTF_8)
            val ok=try{
                require(bytes.size<=768*1024&&generation==repiExportEpoch.get())
                contentResolver.openOutputStream(uri,"w")?.use{out->
                    var offset=0
                    while(offset<bytes.size){
                        check(generation==repiExportEpoch.get())
                        val n=minOf(8192,bytes.size-offset)
                        out.write(bytes,offset,n);offset+=n
                    }
                    out.flush()
                    check(generation==repiExportEpoch.get())
                }?:throw java.io.IOException("NO_OUTPUT")
                generation==repiExportEpoch.get()
            }catch(_:Exception){false}finally{bytes.fill(0)}
            runOnUiThread{
                if(unlocked&&showRepi&&generation==repiExportEpoch.get())
                    repiNotice=if(ok)"模拟结果JSON已保存至所选位置" else "导出未完成，所选位置可能存在不完整文件"
            }
        }
    }
    private fun exportRepiPaper(payload:String){
        if(!unlocked||!showRepi||repiPrivatePanel||pickerPending||documentPickerOutstanding)return
        if(payload.toByteArray(Charsets.UTF_8).size>768*1024){repiNotice="导出数据超限";return}
        repiPendingExport=payload
        pickerPending=true;documentPickerOutstanding=true;pickerLaunchedAtMs=SystemClock.elapsedRealtime()
        updateRepiCapture()
        try{repiExportPicker.launch(if(payload.contains("\"schema\":\"repi.paper.checkpoint.v1\""))"repi-paper-checkpoints.json" else "repi-paper-results.json")}
        catch(_:Exception){
            repiPendingExport=null;pickerPending=false;documentPickerOutstanding=false;pickerLaunchedAtMs=0L
            repiNotice="无法打开系统保存选择器";updateRepiCapture()
        }
    }
    private val repiApi by lazy { RepiNativeApi(BuildConfig.REPI_PRIVATE_ORIGIN) }
    private val repiTrust by lazy { RepiTrustedDeviceStore(this,BuildConfig.REPI_PRIVATE_ORIGIN) }
    private var repiTrustExpiry by mutableStateOf<Long?>(null)
    private var repiPrivatePanel by mutableStateOf(false)
    private val repiPasswordVault by lazy { NativeAdminPasswordCredentials(this) }
    private val repiPasskeyGateway by lazy { NativeAdminPasskeyGateway(this) }
    private var repiPasswordInput by mutableStateOf("")
    private var repiVaultBusy by mutableStateOf(false)
    private var repiVaultAt=0L
    private var repiVaultNotice by mutableStateOf("")
    private fun repiCredentialId():String?=repiApi.origin?.let{"repi:$it"}
    private fun hasRepiVaultSheet():Boolean {
        val age=SystemClock.elapsedRealtime()-repiVaultAt
        return unlocked&&showRepi&&repiPrivatePanel&&repiVaultBusy&&repiVaultAt>0L&&age in 0..90_000L
    }
    private fun cancelRepiVault(){
        repiPasswordVault.cancel()
        repiPasskeyGateway.cancel()
        repiVaultBusy=false;repiVaultAt=0L;repiPasswordInput="";repiVaultNotice=""
    }
    private fun chooseRepiVault(){
        val id=repiCredentialId()?:return
        if(!unlocked||!showRepi||!repiPrivatePanel||repiApiUi.signedIn||repiApiUi.busy||repiVaultBusy)return
        repiVaultBusy=true;repiVaultAt=SystemClock.elapsedRealtime();repiVaultNotice=""
        repiPasswordVault.choose{username,password,error->
            repiVaultBusy=false;repiVaultAt=0L
            if(!unlocked||!showRepi||!repiPrivatePanel)return@choose
            if(!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)){lock();return@choose}
            if(error!=null||username!=id||password.isNullOrBlank()||password.length>1024){
                repiVaultNotice=if(error!=null)"系统未提供密码，请手动输入或重新选择。" else "所选凭据不属于此 REPI 私人服务，未使用。"
                return@choose
            }
            repiPasswordInput=password
            repiVaultNotice="已填入 REPI 密码，请输入动态验证码后登录。"
        }
    }
    private fun saveRepiVault(password:String){
        val id=repiCredentialId()?:return
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiApiUi.signedIn||repiVaultBusy)return
        repiVaultBusy=true;repiVaultAt=SystemClock.elapsedRealtime()
        repiPasswordVault.saveAfterVerifiedLogin(id,password){saved,_->
            repiVaultBusy=false;repiVaultAt=0L
            if(unlocked&&showRepi&&repiPrivatePanel)
                repiVaultNotice=if(saved)"REPI 密码已保存至系统密码箱。" else "未确认保存；仍可手动登录。"
        }
    }
    private var repiApiUi by mutableStateOf(RepiApiUi(false))
    private var repiImportedOffline by mutableStateOf<Pair<Long,RepiImportedReports>?>(null)
    private val repiNetworkIo=Executors.newSingleThreadExecutor()
    private var repiNetworkGeneration=0L
    private fun showRepiPrivatePanel(){
        if(!unlocked||!showRepi||repiApiUi.busy)return
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        repiRendered=false
        repiApiUi=repiApiUi.copy(configured=repiApi.origin!=null,signedIn=repiApi.signedIn())
        repiTrustExpiry=repiTrust.current()?.expiry
        repiPrivatePanel=true
    }
    private fun hideRepiPrivatePanel(){
        repiImportedOffline=null
        cancelRepiVault()
        if(repiApiUi.busy){
            repiNetworkGeneration++
            repiApi.cancelPending()
            repiApiUi=RepiApiUi(repiApi.origin!=null,signedIn=repiApi.signedIn(),message="已取消当前页面请求；服务端在途请求可能仍完成。")
        }
        repiRendered=false
        repiPrivatePanel=false
    }
    private fun repiNetwork(action:(Long)->Pair<RepiReport?,RepiQuota?>,success:String,showReport:Boolean=false,onVerified:(()->Unit)?=null){
        if(!unlocked||!showRepi||!repiPrivatePanel||repiApiUi.busy||repiVaultBusy||repiApi.origin==null)return
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在请求私人服务…")
        repiNetworkIo.execute{
            val result=runCatching{action(sessionEpoch)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val value=result.getOrNull()
                val reason=(result.exceptionOrNull() as? RepiApiFailure)?.reason ?: "NETWORK_OR_RESPONSE_ERROR"
                val signed=repiApi.signedIn()
                val retained=if(signed&&sessionEpoch==repiApi.epoch())repiApiUi else RepiApiUi(true)
                repiApiUi=retained.copy(signedIn=signed,busy=false,
                    message=if(value==null)"请求未完成：$reason" else success,
                    quota=if(signed)value?.second?:retained.quota else null)
                if(value!=null&&signed)onVerified?.invoke()
                if(value!=null&&value.first!=null&&showReport&&signed){
                    repiGeneration.incrementAndGet()
                    repiReports=(listOf(requireNotNull(value.first))+repiReports).take(4)
                    repiNotice="服务端已返回报告 · ${value.first!!.status} · 非实时成交报价"
                    hideRepiPrivatePanel()
                }
            }
        }
    }
    private fun repiLogin(password:String,totp:String,save:Boolean){
        repiPasswordInput=""
        repiImportedOffline=null
        repiApiUi=repiApiUi.copy(offlineStatus=null,offlineCheckedAt=null,offlineError=null,costStress=null,
            bybitReceipt=null,bybitSyncFailed=false,forward=null,forwardFailed=false)
        repiNetwork({sessionEpoch->
            repiApi.login(password,totp,sessionEpoch)
            null to repiApi.quota(sessionEpoch)
        },"私人会话已认证并核查额度",onVerified=if(save){{saveRepiVault(password)}}else null)
    }
    private fun repiPasskey(registration:Boolean){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||repiApi.signedIn()!=registration)return
        val generation=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在核验 REPI 通行密钥服务…")
        repiNetworkIo.execute{
            val result=runCatching{repiApi.passkeyOptions(registration,repiPasskeyGateway::matchesInstalledCertificate,sessionEpoch)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||generation!=repiNetworkGeneration||sessionEpoch!=repiApi.epoch())return@runOnUiThread
                val request=result.getOrNull()
                if(request==null){
                    val code=(result.exceptionOrNull() as? RepiApiFailure)?.reason?:"OPTIONS_INVALID"
                    repiApiUi=repiApiUi.copy(busy=false,message="通行密钥暂不可用：$code；密码与动态码仍可使用")
                    return@runOnUiThread
                }
                if(!repiForeground||!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){lock();return@runOnUiThread}
                repiVaultBusy=true;repiVaultAt=SystemClock.elapsedRealtime();repiPasswordInput=""
                val done:(JSONObject?,String?)->Unit=done@{proof,error->
                    if(!unlocked||!showRepi||!repiPrivatePanel||generation!=repiNetworkGeneration||sessionEpoch!=repiApi.epoch())return@done
                    val allowed=hasRepiVaultSheet()&&lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)&&!(getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceLocked
                    repiVaultBusy=false;repiVaultAt=0L
                    if(!allowed){lock();return@done}
                    if(proof==null||error!=null){
                        repiApiUi=repiApiUi.copy(busy=false,message="通行密钥未完成；可使用原登录方式")
                        return@done
                    }
                    repiNetworkIo.execute{
                        val verified=runCatching{repiApi.passkeyVerify(request,proof)}
                        runOnUiThread{
                            if(!unlocked||!showRepi||!repiPrivatePanel||generation!=repiNetworkGeneration||sessionEpoch!=repiApi.epoch())return@runOnUiThread
                            val signed=repiApi.signedIn()
                            val note=if(verified.isSuccess){if(registration)"服务器确认 REPI 通行密钥登记" else "REPI 通行密钥登录已认证"}else "服务器未确认通行密钥；原登录方式仍可使用"
                            repiApiUi=if(signed&&registration)repiApiUi.copy(busy=false,message=note) else RepiApiUi(true,signed,false,note)
                        }
                    }
                }
                if(registration)repiPasskeyGateway.register(request.challenge,done) else repiPasskeyGateway.signIn(request.challenge,done)
            }
        }
    }
    private fun repiEnrollTrust(){
        if(!repiForeground||!repiApi.signedIn())return
        repiNetwork({g->repiApi.enrollTrust(repiTrust,g);null to null},"服务器已确认七天设备登记",onVerified={repiTrustExpiry=repiTrust.current()?.expiry})
    }
    private fun repiTrustedLogin(){
        if(!repiForeground||repiApi.signedIn())return
        repiPasswordInput="";repiImportedOffline=null
        repiNetwork({g->repiApi.loginTrusted(repiTrust,g);null to null},"可信设备登录已认证")
    }
    private fun repiRevokeTrust(){
        if(!repiForeground||!repiApi.signedIn())return
        repiNetwork({g->repiApi.revokeTrust(repiTrust,g);null to null},"服务器已确认设备撤销",onVerified={repiTrustExpiry=null})
    }
    private fun repiForgetTrust(){
        if(!unlocked||!showRepi||!repiPrivatePanel||repiApiUi.busy||repiApi.signedIn())return
        repiTrust.clear();repiTrustExpiry=null
        repiApiUi=repiApiUi.copy(message="已清除本机密钥；服务器登记未确认撤销")
    }
    private fun repiQuota()=repiNetwork({sessionEpoch->null to repiApi.quota(sessionEpoch)},"额度已更新")
    private fun repiResearch(symbols:List<String>,interval:Int)=repiNetwork({sessionEpoch->
        repiApi.research(symbols,interval,sessionEpoch)
    },"研究报告已返回",true)
    private fun repiTokenResearch(interval:Int)=repiNetwork({sessionEpoch->repiApi.tokenResearch(interval,sessionEpoch)},"代币现货研究报告已返回",true)
    private fun repiSecResearch()=repiNetwork({sessionEpoch->repiApi.secResearch(sessionEpoch)},"SEC 公告快照已返回",true)
    private fun repiCpuResults()=repiNetwork({sessionEpoch->repiApi.cpuResults(sessionEpoch)},"主机训练结果已返回",true)
    private fun repiHistoryBudget(){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn())return
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在读取历史数据额度…")
        repiNetworkIo.execute{
            val result=runCatching{repiApi.historyBudget(sessionEpoch)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val value=result.getOrNull()
                val reason=(result.exceptionOrNull() as? RepiApiFailure)?.reason?:"NETWORK_OR_RESPONSE_ERROR"
                repiApiUi=if(!repiApi.signedIn())RepiApiUi(true,message="会话已失效，请重新认证")
                    else repiApiUi.copy(busy=false,historyBudget=value,message=if(value!=null)"已读取历史数据额度回执" else "历史数据额度未确认：$reason")
            }
        }
    }
    private fun repiOfflineStatus(){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn()||pickerPending||documentPickerOutstanding)return
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在读取离线研究回执…")
        repiNetworkIo.execute{
            val result=runCatching{repiApi.offlineStatus(sessionEpoch)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val value=result.getOrNull()
                val reason=(result.exceptionOrNull() as? RepiApiFailure)?.reason?:"NETWORK_OR_RESPONSE_ERROR"
                if(!repiApi.signedIn()||sessionEpoch!=repiApi.epoch())repiImportedOffline=null
                repiApiUi=repiApiUi.withOfflineRead(value?.research,reason,repiApi.signedIn()&&sessionEpoch==repiApi.epoch(),System.currentTimeMillis()/1000)
                    .withBybitRead(value?.bybit,value==null||value.invalid)
                    .withForward(value?.forward,value==null||value.forwardInvalid)
            }
        }
    }
    private fun repiStressStatus(){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn()||pickerPending||documentPickerOutstanding)return
        val baseline=repiApiUi.offlineStatus?:return
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在读取成本压力回执…")
        repiNetworkIo.execute{
            val result=runCatching{repiApi.stressStatus(sessionEpoch)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val value=result.getOrNull()?.takeIf{it.matches(baseline)}
                val signed=repiApi.signedIn()&&sessionEpoch==repiApi.epoch()
                val reason=(result.exceptionOrNull() as? RepiApiFailure)?.reason?:"BASELINE_OR_RESPONSE_MISMATCH"
                repiApiUi=if(!signed)RepiApiUi(true,message="会话已失效，请重新认证")
                    else repiApiUi.copy(busy=false,costStress=value,message=if(value!=null)"已读取成本压力回执" else "压力回执未确认：$reason")
            }
        }
    }
    private fun repiCampaign(){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn())return
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在读取长期研究回执…")
        repiNetworkIo.execute{
            val result=runCatching{repiApi.campaign(sessionEpoch)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val value=result.getOrNull()
                val reason=(result.exceptionOrNull() as? RepiApiFailure)?.reason?:"NETWORK_OR_RESPONSE_ERROR"
                val signed=repiApi.signedIn()&&sessionEpoch==repiApi.epoch()
                repiApiUi=repiApiUi.withCampaignRead(value,reason,signed,java.time.Instant.now().epochSecond)
            }
        }
    }
    private fun repiAuto(enabled:Boolean?){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn())return
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在同步自动研究设置…")
        repiNetworkIo.execute{
            val result=runCatching{repiApi.cpuAuto(enabled,sessionEpoch)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val signed=repiApi.signedIn()
                val value=result.getOrNull()
                repiApiUi=if(!signed)RepiApiUi(true,message="会话已失效，请重新认证")
                else repiApiUi.copy(busy=false,automation=value,message=if(value==null)"未确认自动研究状态，请重新查询" else "已获取主机自动研究状态")
            }
        }
    }
    private fun repiJob(mode:String?,cancelId:String?,costs:RepiSimulationCosts?){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn())return
        // Explicit dialog-confirmed submissions may occur before activity focus returns.
        if(mode==null&&cancelId==null&&!hasWindowFocus())return
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        val datasetId=if(mode=="HISTORY")repiApiUi.dataset?.id else null
        repiApiUi=repiApiUi.copy(busy=true,message="正在与主机同步任务…")
        repiNetworkIo.execute{
            val result=runCatching{repiApi.cpuJob(mode,cancelId,sessionEpoch,datasetId,costs)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val signed=repiApi.signedIn()
                val value=result.getOrNull()
                val reason=(result.exceptionOrNull() as? RepiApiFailure)?.reason?:"NETWORK_OR_RESPONSE_ERROR"
                repiApiUi=repiApiUi.copy(signedIn=signed,busy=false,job=if(signed)value else null,jobHistory=if(signed)repiApiUi.jobHistory else null,dataset=if(signed)repiApiUi.dataset else null,automation=if(signed)repiApiUi.automation else null,
                    message=if(value!=null)"主机已返回任务状态" else "未确认任务状态：$reason；请查询状态，勿重复提交。")
            }
        }
    }
    private val repiOfflineStatusPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val safe=pickerPending&&pickerReturnAllowed()
        pickerPending=false;documentPickerOutstanding=false;pickerLaunchedAtMs=0L
        if(!safe||!unlocked||!showRepi||!repiPrivatePanel){lock();return@registerForActivityResult}
        updateRepiCapture()
        if(uri==null||uri.scheme!="content"||!repiApi.signedIn())return@registerForActivityResult
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在本地校验研究成果…")
        repiNetworkIo.execute{
            val result=runCatching{
                contentResolver.openInputStream(uri)?.use{RepiImportedReports.read(it){check(repiApi.epoch()==sessionEpoch)}}?:throw java.io.IOException("NO_INPUT")
            }
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                if(!repiApi.signedIn()||repiApi.epoch()!=sessionEpoch){
                    repiImportedOffline=null
                    repiApiUi=RepiApiUi(repiApi.origin!=null,signedIn=repiApi.signedIn(),message="会话已改变，请重新导入")
                    return@runOnUiThread
                }
                val value=result.getOrNull()
                if(value!=null)repiImportedOffline=sessionEpoch to (repiImportedOffline?.takeIf{it.first==sessionEpoch}?.second?:RepiImportedReports()).merge(value)
                repiApiUi=repiApiUi.copy(busy=false,message=if(value!=null)"已导入本地文件，来源未经主机验证" else "本地成果格式无效或超限；原报告保留")
            }
        }
    }
    private fun importRepiOfflineStatus(){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn()||pickerPending||documentPickerOutstanding)return
        pickerPending=true;documentPickerOutstanding=true;pickerLaunchedAtMs=SystemClock.elapsedRealtime()
        updateRepiCapture()
        try{repiOfflineStatusPicker.launch(arrayOf("application/json","text/plain","application/octet-stream"))}
        catch(_:Exception){pickerPending=false;documentPickerOutstanding=false;pickerLaunchedAtMs=0L;repiApiUi=repiApiUi.copy(message="无法打开成果文件选择器");updateRepiCapture()}
    }
    private val repiDatasetPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val safe=pickerPending&&pickerReturnAllowed()
        pickerPending=false;documentPickerOutstanding=false;pickerLaunchedAtMs=0L
        if(!safe||!unlocked||!showRepi||!repiPrivatePanel){lock();return@registerForActivityResult}
        updateRepiCapture()
        if(uri==null||uri.scheme!="content"||!repiApi.signedIn())return@registerForActivityResult
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,dataset=null,message="正在校验并上传所选数据集…")
        repiNetworkIo.execute{
            val result=runCatching{
                val out=ByteArrayOutputStream()
                contentResolver.openInputStream(uri)?.use{input->
                    val buf=ByteArray(8192)
                    while(true){
                        check(repiApi.epoch()==sessionEpoch)
                        val n=input.read(buf);if(n<0)break
                        require(out.size()+n<=384*1024);out.write(buf,0,n)
                    }
                }?:throw java.io.IOException("NO_INPUT")
                val raw=out.toByteArray()
                try{repiApi.uploadDataset(raw,sessionEpoch)}finally{raw.fill(0)}
            }
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val signed=repiApi.signedIn();val d=result.getOrNull()
                repiApiUi=repiApiUi.copy(signedIn=signed,busy=false,dataset=if(signed)d else null,automation=if(signed)repiApiUi.automation else null,
                    job=if(signed)repiApiUi.job else null,jobHistory=if(signed)repiApiUi.jobHistory else null,
                    message=if(d!=null)"数据集已校验；请单独确认训练" else "上传未确认：检查文件格式、大小及会话；未启动训练")
            }
        }
    }
    private fun repiUploadDataset(){
        if(!unlocked||!showRepi||!repiPrivatePanel||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn()||pickerPending||documentPickerOutstanding)return
        pickerPending=true;documentPickerOutstanding=true;pickerLaunchedAtMs=SystemClock.elapsedRealtime()
        updateRepiCapture()
        try{repiDatasetPicker.launch(arrayOf("application/json","text/plain","application/octet-stream"))}
        catch(_:Exception){pickerPending=false;documentPickerOutstanding=false;pickerLaunchedAtMs=0L;repiApiUi=repiApiUi.copy(message="无法打开文件选择器");updateRepiCapture()}
    }
    private fun repiJobHistory(){
        if(!unlocked||!showRepi||!repiPrivatePanel||!repiForeground||repiApiUi.busy||repiVaultBusy||!repiApi.signedIn())return
        val epoch=++repiNetworkGeneration
        val sessionEpoch=repiApi.epoch()
        repiApiUi=repiApiUi.copy(busy=true,message="正在读取任务历史…")
        repiNetworkIo.execute{
            val result=runCatching{repiApi.cpuJobHistory(sessionEpoch)}
            runOnUiThread{
                if(!unlocked||!showRepi||!repiPrivatePanel||epoch!=repiNetworkGeneration)return@runOnUiThread
                val signed=repiApi.signedIn()
                val history=result.getOrNull()
                val reason=(result.exceptionOrNull() as? RepiApiFailure)?.reason?:"NETWORK_OR_RESPONSE_ERROR"
                repiApiUi=repiApiUi.copy(signedIn=signed,busy=false,job=if(signed)repiApiUi.job else null,
                    jobHistory=if(signed)history else null,dataset=if(signed)repiApiUi.dataset else null,automation=if(signed)repiApiUi.automation else null,message=if(history!=null)"已读取任务历史" else "历史读取失败：$reason")
            }
        }
    }
    private fun repiReadJob(id:String)=repiNetwork({epoch->repiApi.cpuJobReport(id,epoch) to null},"历史任务报告已返回",true)
    private fun repiJobReport(){
        if(!unlocked||!showRepi||!repiPrivatePanel||repiApiUi.busy||!repiApi.signedIn())return
        val report=repiApiUi.job?.report?:return
        repiGeneration.incrementAndGet()
        repiReports=(listOf(report)+repiReports).take(4)
        repiNotice="主机已返回历史研究报告 · 非实盘"
        hideRepiPrivatePanel()
    }
    private fun repiLogout(){
        repiImportedOffline=null
        repiNetwork({sessionEpoch->try{repiApi.logout(sessionEpoch)}finally{repiTrust.clear()};null to null},"已退出私人服务")
        repiTrustExpiry=null
    }
    private var repiRendered=false
    private var repiForeground by mutableStateOf(false)
    private val repiGeneration=AtomicLong()
    private val repiIo=Executors.newSingleThreadExecutor()
    // Only the native, unlocked REPI research surface may be captured.
    private fun updateRepiCapture(){
        val deviceLocked=(getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceLocked
        if(unlocked&&showRepi&&!repiPrivatePanel&&repiRendered&&repiForeground&&hasWindowFocus()&&!pickerPending&&!documentPickerOutstanding&&!deviceLocked)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    private val repiPicker=registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
        val safe=pickerPending&&pickerReturnAllowed()
        pickerPending=false;pickerLaunchedAtMs=0L;documentPickerOutstanding=false
        if(!safe||!unlocked||!showRepi){lock();return@registerForActivityResult}
        updateRepiCapture()
        if(uris.isEmpty())return@registerForActivityResult
        if(uris.size>RepiOfflinePolicy.MAX_IMPORT_FILES){repiNotice="单次最多4份报告";return@registerForActivityResult}
        val generation=repiGeneration.incrementAndGet()
        repiNotice="正在自动校验报告…"
        repiIo.execute{
            val payload=try{
                var total=0
                uris.map{uri->
                    require(uri.scheme=="content")
                    val out=ByteArrayOutputStream()
                    contentResolver.openInputStream(uri)?.use{input->
                        val buf=ByteArray(8192)
                        while(true){val n=input.read(buf);if(n<0)break
                            if(n==0)continue
                            total+=n;require(total<=RepiOfflinePolicy.MAX_IMPORT_BYTES)
                            out.write(buf,0,n)
                        }
                    }?:throw IllegalArgumentException("unreadable")
                    RepiNativeParser.parse(out.toByteArray().toString(Charsets.UTF_8))
                }
            }catch(_:Exception){null}
            runOnUiThread{
                if(!unlocked||!showRepi||generation!=repiGeneration.get())return@runOnUiThread
                if(payload==null){repiNotice="导入失败：报告无效或超过384 KiB；原报告保留。";return@runOnUiThread}
                repiReports=payload
                repiNotice="已自动校验 ${payload.size} 份报告 · 仅保存在当前会话内存"
            }
        }
    }
    private fun clearRepiReports(){
        repiGeneration.incrementAndGet()
        repiReports=emptyList()
        repiNotice="已清空当前报告"
    }
    private fun selectRepi(){
        if(!unlocked||!showProductChooser||documentPickerOutstanding)return
        repiGeneration.incrementAndGet()
        repiRendered=false
        repiNotice="原生离线研究 · 不连接交易账户"
        showRepi=true
    }
    private fun closeRepi(){
        repiImportedOffline=null
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        repiRendered=false
        repiPrivatePanel=false
        cancelRepiVault()
        repiNetworkGeneration++
        repiApi.clear()
        repiApiUi=RepiApiUi(repiApi.origin!=null)
        repiGeneration.incrementAndGet()
        repiReports=emptyList()
        clearRepiPaper()
        repiPaperControl=RepiPaperControl()
        dismissRepiCheckpoint()
        showRepi=false;repiNotice=""
    }
    private fun importRepiReports(){
        if(!unlocked||!showRepi||pickerPending||documentPickerOutstanding)return
        pickerPending=true;documentPickerOutstanding=true;pickerLaunchedAtMs=SystemClock.elapsedRealtime()
        updateRepiCapture()
        try{repiPicker.launch(arrayOf("application/json","text/plain","application/octet-stream"))}
        catch(_:Exception){pickerPending=false;documentPickerOutstanding=false;pickerLaunchedAtMs=0L;repiNotice="无法打开系统文件选择器";updateRepiCapture()}
    }

    // Public directory metadata only; independent of mail and owner sessions.
    private val avenqirStatusIo = Executors.newSingleThreadExecutor()
    private val avenqirStatusPrefs by lazy {
        getSharedPreferences("avenqir_public_status_v1", MODE_PRIVATE)
    }
    private var avenqirAutoCheck by mutableStateOf(false)
    private var avenqirStatusBusy by mutableStateOf(false)
    private var avenqirPublicStatus by mutableStateOf<AvenqirPublicStatus?>(null)
    private var avenqirStatusIssue by mutableStateOf<AvenqirCheckIssue?>(null)
    private val avenqirStatusGate = AvenqirStatusGate()
    private var avenqirDirectorySeen by mutableStateOf(false)
    // Explicit activity result from the isolated, visible first-party browser.
    // No cookies, account data, query text or private page contents cross processes.
    private val avenqirVisit = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK &&
            result.data?.getBooleanExtra("avenqir_directory_rendered", false) == true) {
            avenqirDirectorySeen = true
        }
    }
    private fun refreshAvenqirPublicStatus() {
        if (!unlocked || !avenqirAutoCheck || avenqirStatusBusy ||
            !avenqirStatusGate.tryStart(SystemClock.elapsedRealtime())) return
        avenqirStatusBusy = true
        avenqirStatusIssue = null
        avenqirStatusIo.execute {
            val result = AvenqirPublicStatusClient.fetch()
            runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    avenqirStatusBusy = false
                    if (result.status != null) avenqirPublicStatus = result.status
                    avenqirStatusIssue = result.issue
                }
            }
        }
    }
    private fun updateAvenqirAutoCheck(enabled: Boolean) {
        avenqirAutoCheck = enabled
        avenqirStatusPrefs.edit().putBoolean("enabled", enabled).apply()
        if (enabled) refreshAvenqirPublicStatus()
    }
    private fun avenqirStatusLabel(): String = when {
        !avenqirAutoCheck -> "可直接打开目录 · 自动状态检查未开启"
        avenqirStatusBusy -> "正在检查公开目录…"
        avenqirStatusIssue != null -> when (avenqirStatusIssue) {
            AvenqirCheckIssue.BROWSER_REQUIRED -> if (avenqirDirectorySeen) "本次已确认目录页面可用 · 自动接口仍需浏览器验证" else "自动接口需浏览器验证 · 点击正常打开目录"
            AvenqirCheckIssue.LOCAL_POLICY -> "自动检查因本地会话隔离跳过 · 可正常手动打开"
            AvenqirCheckIssue.NETWORK -> "自动检查网络未确认 · 可手动打开"
            AvenqirCheckIssue.HTTP -> "公开接口响应异常 · 可手动打开网页"
            else -> "公开目录数据未确认 · 可手动打开"
        }
        avenqirPublicStatus != null -> "最近检查：接口可访问 · 后台条目 ${avenqirPublicStatus!!.count} 条（不含内置目录）"
        else -> "公开目录尚未检查"
    }
    private var message by mutableStateOf("使用设备生物识别或锁屏凭据解锁。")
    private var showClearConfirm by mutableStateOf(false)
    private var showClearDeviceConfirm by mutableStateOf(false)
    private var showTools by mutableStateOf(false)
    private var appearanceMode by mutableStateOf(OrbitAppearanceMode.SYSTEM)
    private fun chooseAppearanceMode(next: OrbitAppearanceMode) {
        appearanceMode=next
        getSharedPreferences("orbit_appearance_v1",MODE_PRIVATE)
            .edit().putString("mode",next.name).apply()
    }
    private var nativeInbox by mutableStateOf<NativeInboxSnapshot?>(null)
    private data class NativeListValidator(val device: String, val mailbox: String,
        val token: String, val rows: List<NativeMailRow>)
    // Memory only; never reuse encrypted offline history as a conditional validator.
    private var nativeListValidator: NativeListValidator? = null
    private val nativeDeviceClient by lazy { NativeDeviceClient(applicationContext) }
    private val nativeIo = Executors.newSingleThreadExecutor()
    // Mail detail reads must not queue behind mailbox sync, transfers or FCM calls.
    private val nativeReadIo = Executors.newSingleThreadExecutor()
    // Bounded, per-mailbox in-memory detail reuse; never write plaintext to disk.
    private val ordinaryDetailCache=LinkedHashMap<String,Pair<Long,NativeMailDetail>>(16,0.75f,true)
    private fun ordinaryDetailKey(box:String,id:String)=box+":"+id
    private val nativeRequestGeneration = AtomicLong(0)
    private val ordinaryReadGeneration = AtomicLong(0)
    private val nativeOfflineCache by lazy { NativeOfflineMailboxCache(applicationContext) }
    private var nativeLastSuccessfulSyncMs = 0L
    // Skip duplicate HTTP requests when a successful snapshot is still fresh.
    private fun refreshNativeApiIfNeeded() {
        val age=SystemClock.elapsedRealtime()-nativeLastSuccessfulSyncMs
        if(nativeApiActive && nativeInbox != null && nativeLastSuccessfulSyncMs>0L &&
            age in 0..45_000L) return
        refreshNativeApi()
    }
    private var nativeApiActive by mutableStateOf(false)
    private var nativeApiLoading by mutableStateOf(false)
    private var nativeApiNotice by mutableStateOf("")
    private var nativeMutationNotice by mutableStateOf("")
    private var nativeMutationDevice by mutableStateOf<String?>(null)
    private var nativeMutationBusy by mutableStateOf(false)
    private val nativeMutationGeneration=AtomicLong(0)
    private var showNativePairDialog by mutableStateOf(false)
    private var nativePairLabel by mutableStateOf("我的 Android 手机")
    private var nativePairPassword by mutableStateOf("")
    private var nativePairTotp by mutableStateOf("")
    // Native credentials are transient Compose state, never a WebView Cookie.
    private var nativeLoginEmail by mutableStateOf("")
    private var nativeLoginPassword by mutableStateOf("")
    private var nativeLoginTotp by mutableStateOf("")
    private var nativeLoginBusy by mutableStateOf(false)
    private var nativeLoginError by mutableStateOf("")
    private var pendingPairNonce: String? = null
    private var showNativeMail by mutableStateOf(true)
    private var showNativeAccountDetails by mutableStateOf(false)
    private var accountFriendsEntry by mutableStateOf(false)
    private var confirmAdminFriendsEntry by mutableStateOf(false)
    private var showHumanVerificationPrompt by mutableStateOf(false)
    private var humanVerificationFlow = false
    private var humanVerificationBaseline = emptySet<String>()
    private var humanVerificationCode by mutableStateOf("")
    private var lastHumanVerificationPromptAtMs = 0L
    private var showNativeClosureInfo by mutableStateOf(false)
    private val accountOverviewClient by lazy { NativeAccountOverviewClient() }
    private val accountOverviewIo = Executors.newSingleThreadExecutor()
    private val accountOverviewGeneration = AtomicLong(0)
    private var accountOverview by mutableStateOf<NativeAccountOverview?>(null)
    private var accountOverviewBusy by mutableStateOf(false)
    private var accountOverviewError by mutableStateOf("")
    // All regular tabs are Compose surfaces. Website views are explicit fallback only.
    private var showNativeToolsPanel by mutableStateOf(true)
    private var adminSearchQuery by mutableStateOf("")
    private var adminQuickMenuOpen by mutableStateOf(false)
    private var adminQuickActionsExpanded by mutableStateOf(false)
    private val adminTriageStore by lazy { AdminMailTriageStore(applicationContext) }
    private var showOrdinaryMailSearch by mutableStateOf(false)
    private var showAdminMailSearch by mutableStateOf(false)
    private var showInternalMail by mutableStateOf(false)
    private var showAdminVerificationCenter by mutableStateOf(false)
    // Administrator authentication never consumes ordinary-account native grants.
    // The existing first-party admin session is read by a separate native client.
    private val nativeAdminClient by lazy { NativeAdminClient(applicationContext) }
    private val adminPasswordCredentials by lazy { NativeAdminPasswordCredentials(this) }
    private val nativeAdminPasskeys by lazy { NativeAdminPasskeyGateway(this) }
    private var adminPasskeyCapability by mutableStateOf<NativeAdminPasskeyGateway.Capability?>(null)
    private var adminPasskeyEnrollment by mutableStateOf<NativeAdminPasskeyGateway.Enrollment?>(null)
    private var adminPasskeyEnrollmentNotice by mutableStateOf("尚未核实服务器登记状态")
    private var adminPasskeyProbeAtMs=0L
    private var adminPasskeyProbeBusy by mutableStateOf(false)
    private var adminPasskeyAvailability by mutableStateOf("尚未核验通行密钥服务")
    private var adminPasskeyBusy by mutableStateOf(false)
    private var adminPasskeyNotice by mutableStateOf("")
    private var adminPasskeyReauthAction by mutableStateOf("")
    private var adminPasskeySheetAtMs=0L
    private val adminPasskeyGeneration=AtomicLong(0)
    private fun hasPasskeySheet():Boolean {
        val delta=SystemClock.elapsedRealtime()-adminPasskeySheetAtMs
        return adminPasskeySheetAtMs>0L && delta in 0..90_000L
    }
    private val adminIo = Executors.newSingleThreadExecutor()
    private val adminReadIo = Executors.newFixedThreadPool(4)
    private val adminDetailCache=LinkedHashMap<String,Pair<Long,AdminNativeDetail>>(16,0.75f,true)
    private val adminInboxReadGeneration=AtomicLong(0)
    private val adminDetailReadGeneration=AtomicLong(0)
    private var adminInboxLoading by mutableStateOf(false)
    private fun adminDetailKey(box:AdminNativeMailbox,id:String)=
        (if(box.privateMailbox)"p:" else "o:")+box.id+":"+id
    private val adminGeneration = AtomicLong(0)
    private var adminBusy by mutableStateOf(false)
    private var adminMailboxListLoading by mutableStateOf(false)
    private var adminMessageLoading by mutableStateOf(false)
    private var adminAuthenticated by mutableStateOf(false)
    private var adminUsername by mutableStateOf("")
    private var exactAgendaAdmin by mutableStateOf(false)
    private var adminSignInUsername by mutableStateOf("")
    private var adminSignInPassword by mutableStateOf("")
    private var adminTrustThisDevice by mutableStateOf(false)
    private var adminTrustDays by mutableStateOf(7)
    private var adminRememberSystemPassword by mutableStateOf(false)
    private var adminLoginVerificationPending by mutableStateOf(false)
    private var adminSystemCredentialBusy by mutableStateOf(false)
    private var adminCredentialNotice by mutableStateOf("")
    private var adminSessionUnknown by mutableStateOf(false)
    // In memory until the complete server password+2FA exchange succeeds.
    private var adminPasswordSavePending: Pair<String,String>? = null
    private var adminCredentialSheetStartedAtMs = 0L
    private fun cancelAdminPasswordCredentialAction(){
        adminPasswordCredentials.cancel()
        adminSystemCredentialBusy=false
        adminCredentialSheetStartedAtMs=0L
        adminPasswordSavePending=null
        adminSignInPassword=""
    }
    private fun hasActiveCredentialSheet():Boolean {
        val age=SystemClock.elapsedRealtime()-adminCredentialSheetStartedAtMs
        return adminSystemCredentialBusy && adminCredentialSheetStartedAtMs>0L &&
            age in 0..90_000L
    }
    private var adminTotpCode by mutableStateOf("")
    private var adminTotpRequired by mutableStateOf(false)
    private var adminError by mutableStateOf("")
    private var adminMailboxes by mutableStateOf<List<AdminNativeMailbox>>(emptyList())
    private var adminMessages by mutableStateOf<List<AdminNativeMessage>>(emptyList())
    private var adminMessagesLoaded by mutableStateOf(false)
    private var adminMessagesError by mutableStateOf("")
    private var adminLastMessageSyncMs=0L
    private var adminLastMailboxSyncMs=0L
    private var adminSelectedMailbox by mutableStateOf<AdminNativeMailbox?>(null)
    private var adminSelectedMessage by mutableStateOf<AdminNativeDetail?>(null)
    private var adminSelectedMessageId by mutableStateOf<String?>(null)
    private var adminPrivateDomainOptions by mutableStateOf<List<AdminCreateDomainOption>>(emptyList())
    private var adminOrdinaryDomainOptions by mutableStateOf<List<AdminCreateDomainOption>>(emptyList())
    private var adminMailboxFilter by mutableStateOf("全部")
    private var adminMailboxFiltersExpanded by mutableStateOf(false)
    private var adminDomainFiltersExpanded by mutableStateOf(false)
    private var adminRecordFiltersExpanded by mutableStateOf(false)
    private var adminRegistrationFiltersExpanded by mutableStateOf(false)
    private var adminRegistrationSearch by mutableStateOf("")
    private var adminRegistrationSourceFilter by mutableStateOf("全部")
    private var adminRegisteredAccounts by mutableStateOf<List<AdminRegisteredAccount>>(emptyList())
    private var adminRegistrationFetchLimit by mutableStateOf(100)
    private var adminSelectedRegistration by mutableStateOf<AdminRegisteredAccount?>(null)
    private var adminDomainSearch by mutableStateOf("")
    private var adminDomainSourceFilter by mutableStateOf("邮箱登记")
    private var adminDomainStateFilter by mutableStateOf("全部")
    private var adminRecordSearch by mutableStateOf("")
    private var adminRecordStateFilter by mutableStateOf("全部")
    private var adminRecordSourceFilter by mutableStateOf("全部")
    private var adminLedgerTab by mutableStateOf("internal")
    private var adminExternalEmails by mutableStateOf<List<AdminExternalEmail>>(emptyList())
    private var adminSelectedExternalEmail by mutableStateOf<AdminExternalEmail?>(null)
    private var adminSelectedExternalDetail by mutableStateOf<AdminExternalEmailDetail?>(null)
    private var adminExternalDetailBusy by mutableStateOf(false)
    private var adminExternalDetailError by mutableStateOf("")
    private val adminExternalDetailGeneration=AtomicLong(0)
    private val adminLoadedAt=mutableMapOf<String,Long>()
    // All administrator management panes are native Compose, never website links.
    private var adminPane by mutableStateOf("mailboxes")
    private var adminManagedDomains by mutableStateOf<List<AdminManagedDomain>>(emptyList())
    private var adminInventoryDomains by mutableStateOf<List<AdminInventoryDomain>>(emptyList())
    private var adminInventoryStatus by mutableStateOf("")
    private var adminSelectedDomain by mutableStateOf<AdminManagedDomain?>(null)
    private var adminRecordedAddresses by mutableStateOf<List<AdminRecordedAddress>>(emptyList())
    private var adminActivationTarget by mutableStateOf<AdminMailboxActivationIntent?>(null)
    private var adminActivationError by mutableStateOf("")
    private var adminActivationNotice by mutableStateOf("")
    private var adminActivationEvidenceReady by mutableStateOf(false)
    private val adminActivationGeneration = AtomicLong(0)
    private var adminSecurityState by mutableStateOf<AdminSecurityState?>(null)
    // Administrator-owned registration policy, never shared with ordinary login.
    private var adminRegPolicy by mutableStateOf<JSONObject?>(null)
    private var adminRegMode by mutableStateOf("open")
    private var adminRegStart by mutableStateOf("")
    private var adminRegOpen by mutableStateOf("60")
    private var adminRegClosed by mutableStateOf("1380")
    private var adminRegQuota by mutableStateOf("")
    private var adminRegPassword by mutableStateOf("")
    private var adminRegTotp by mutableStateOf("")
    private var adminRegMessage by mutableStateOf("")
    private var adminRegMenuOpen by mutableStateOf(false)
    private var showAdminRegConfirm by mutableStateOf(false)
    private var adminDeleteTarget by mutableStateOf<AdminNativeMailbox?>(null)
    private var adminDeleteError by mutableStateOf("")
    private var adminMutationNotice by mutableStateOf("")
    private var adminRevokeTrustedTarget by mutableStateOf<AdminTrustedDevice?>(null)
    private var showAdminCreateDialog by mutableStateOf(false)
    private var adminCreatePrivate by mutableStateOf(true)
    private var adminCreateLocal by mutableStateOf("")
    private var adminCreateDomain by mutableStateOf("")
    private var adminCreateDomainQuery by mutableStateOf("")
    private var adminCreateDomainExpanded by mutableStateOf(false)
    private var adminCreateLookupRows by mutableStateOf<List<AdminRecordedAddress>>(emptyList())
    private var adminCreateLookupAllowed by mutableStateOf<Set<String>>(emptySet())
    private var adminCreateLookupReady by mutableStateOf(false)
    private var adminCreateLookupBusy by mutableStateOf(false)
    private var adminCreateLookupNotice by mutableStateOf("")
    private var adminCreateFailure by mutableStateOf("")
    private val adminCreateLookupGeneration = AtomicLong(0)
    // Private mail is a separate sender service with a separate mail_session.
    private val privateMailClient by lazy { NativePrivateMailClient() }
    private val privateMailIo = Executors.newSingleThreadExecutor()
    private val privateMailGeneration = AtomicLong(0)
    private var privateMailBusy by mutableStateOf(false)
    private var privateMailReady by mutableStateOf(false)
    private var privateMailError by mutableStateOf("")
    private var privateMailNotice by mutableStateOf("")
    private var privateMailFrom by mutableStateOf(NativePrivateMailClient.SENDERS.first())
    private var privateMailTo by mutableStateOf("")
    private var privateMailCc by mutableStateOf("")
    private var privateMailBcc by mutableStateOf("")
    private var privateMailSubject by mutableStateOf("")
    private var privateMailText by mutableStateOf("")
    private var privateMailScheduledAt by mutableStateOf("")
    private var privateMailExpandCc by mutableStateOf(false)
    private var privateMailSenderDropdown by mutableStateOf(false)
    private var privateMailRequestId by mutableStateOf(UUID.randomUUID().toString())
    private var privateMailFiles by mutableStateOf<List<NativeSelectedFile>>(emptyList())
    private var privateMailLastScheduledId by mutableStateOf("")
    private val privateDraftStore by lazy { PrivateMailDraftStore(applicationContext) }
    private val privateContactsStore by lazy { PrivateContactsStore(applicationContext) }
    private val privateSentStore by lazy { PrivateSentStore(applicationContext) }
    private var privateDraftOwner by mutableStateOf<String?>(null)
    private var privateDraftLinked = false
    private var privateDraftAttempted by mutableStateOf(false)
    private var privateDraftConfirm by mutableStateOf("")
    private fun privateDraftScope(): String? =
        privateDraftOwner?.takeIf { unlocked && workspace == MailWorkspace.ADMIN &&
            adminAuthenticated && privateMailReady && it == adminUsername &&
            PrivateMailDraftStore.validOwner(it) }
    private fun resetPrivateDraftIdentity() {
        privateDraftStore.invalidate()
        privateContactsStore.invalidate()
        privateSentStore.invalidate()
        privateMailLastScheduledId = ""
        privateDraftOwner = null
        privateDraftLinked = false
        privateDraftAttempted = false
        privateDraftConfirm = ""
    }
    private fun clearPrivateCompose() {
        privateMailFrom = NativePrivateMailClient.SENDERS.first()
        privateMailTo = ""
        privateMailCc = ""
        privateMailBcc = ""
        privateMailSubject = ""
        privateMailText = ""
        privateMailScheduledAt = ""
        privateMailFiles = emptyList()
        privateMailExpandCc = false
        privateMailSenderDropdown = false
        privateMailRequestId = UUID.randomUUID().toString()
        privateDraftLinked = false
        privateDraftAttempted = false
    }
    private fun privateDraftAction(action: String) {
        val owner = privateDraftScope() ?: return
        if (privateMailBusy || action !in setOf("save","load","delete")) return
        if (action != "delete" && privateDraftAttempted) {
            privateMailError = "本封邮件已尝试提交，请先确认发送结果；不覆盖或恢复草稿。"
            return
        }
        val draft = PrivateMailDraft(privateMailFrom,privateMailTo,privateMailCc,
            privateMailBcc,privateMailSubject,privateMailText,privateMailScheduledAt,privateMailRequestId)
        if (action == "save" && (privateMailFiles.isNotEmpty() || !draft.nonEmpty())) {
            privateMailError = "仅保存非空文字草稿；请先移除附件。"
            return
        }
        val epoch = privateDraftStore.epoch()
        val generation = privateMailGeneration.incrementAndGet()
        privateMailBusy = true
        privateMailError = ""
        privateMailNotice = ""
        privateMailIo.execute {
            val loaded = if (action == "load") privateDraftStore.load(owner) else null
            val ok = when (action) {
                "save" -> privateDraftStore.save(owner,draft,epoch)
                "delete" -> privateDraftStore.delete(owner,epoch)
                else -> loaded != null
            }
            runOnUiThread {
                if (privateMailGeneration.get() != generation || privateDraftScope() != owner)
                    return@runOnUiThread
                privateMailBusy = false
                if (!ok) {
                    privateMailError = if (action == "load") "没有可恢复的有效本地草稿（可能过期或无法解密）。"
                        else "本地加密草稿操作未成功。"
                    return@runOnUiThread
                }
                if (loaded != null) {
                    privateMailFrom=loaded.from
                    privateMailTo=loaded.to
                    privateMailCc=loaded.cc
                    privateMailBcc=loaded.bcc
                    privateMailSubject=loaded.subject
                    privateMailText=loaded.text
                    privateMailScheduledAt=loaded.schedule
                    privateMailRequestId=loaded.requestId
                    privateMailFiles=emptyList()
                    privateMailExpandCc=loaded.cc.isNotBlank() || loaded.bcc.isNotBlank()
                    privateDraftLinked=true
                } else privateDraftLinked=action=="save"
                privateMailNotice=when(action) {
                    "save" -> "文字草稿已在本机加密保存（30 天内可恢复）。"
                    "load" -> "草稿已恢复；请检查内容和定时时间，不会自动发送。"
                    else -> "本账号的本地草稿已删除。"
                }
            }
        }
    }

    private var webLoginInProgress by mutableStateOf(false)
    private var nativeSearchQuery by mutableStateOf("")
    private var nativeCodesOnly by mutableStateOf(false)
    private var pendingNativeMessageId by mutableStateOf<String?>(null)
    private var nativeMailDetail by mutableStateOf<NativeMailDetail?>(null)
    private data class AttachmentSave(val mailbox:String,val message:String,val device:String,val generation:Long,val saveEpoch:Long,val file:NativeAttachment)
    private var pendingAttachmentSave:AttachmentSave?=null
    private val attachmentSaveEpoch=AtomicLong(0)
    private var attachmentSaving by mutableStateOf(false)
    private var nativeReadCommandUnavailable by mutableStateOf(false)
    private var showCreateMailbox by mutableStateOf(false)
    private var nativeCreateLocal by mutableStateOf("")
    private var nativeCreateDomain by mutableStateOf("")
    private var nativePickedFiles by mutableStateOf<List<NativeSelectedFile>>(emptyList())
    private val nativeTransferIo=Executors.newSingleThreadExecutor()
    private val transferCheckpoint by lazy{NativeTransferCheckpointStore(applicationContext)}
    private val receiveCheckpoint by lazy{NativeTransferCheckpointStore(applicationContext,receiving=true)}
    private val transferEpoch=AtomicLong(0)
    private var transferLink by mutableStateOf("")
    private var transferShare by mutableStateOf("")
    private var transferBusy by mutableStateOf(false)
    private var transferNotice by mutableStateOf("")
    private var transferPrepared:NativeLargeDropReceiver.Prepared?=null
    private var transferFilename by mutableStateOf("")
    private var transferSize by mutableStateOf(0L)
    private var transferPickerEpoch=0L
    private fun transferCurrent(epoch:Long)=unlocked&&activeSection==MailSection.TRANSFER&&transferEpoch.get()==epoch
    private fun invalidateTransferReceive(){
        transferEpoch.incrementAndGet()
        val p=transferPrepared;transferPrepared=null
        transferLink="";transferShare="";transferBusy=false;transferFilename="";transferSize=0L;transferNotice=""
        if(p!=null){p.wipe();try{nativeTransferIo.execute{NativeLargeDropReceiver.cancel(p)}}catch(_:Exception){}}
    }
    private fun uploadNativeTransfer(ttl:Int,downloads:Int,password:String,totp:String){
        val device=nativeDeviceClient.currentId()?:return
        if(!unlocked||workspace!=MailWorkspace.ORDINARY||activeSection!=MailSection.TRANSFER||transferBusy||transferPrepared!=null)return
        val files=nativePickedFiles.map{file->NativeLargeDropUploader.Source(file.displayName,file.sizeBytes){contentResolver.openInputStream(file.uri)}}
        if(NativeLargeDropUploader.total(files)==null){transferNotice="请选择大小已知且合计不超过100 MiB的文件。";return}
        transferShare="";transferBusy=true;transferNotice="正在复核身份、额度并在本机加密暂存…"
        val epoch=transferEpoch.incrementAndGet()
        nativeTransferIo.execute{
            val result=NativeTransferCheckpointStore.exclusive({NativeLargeDropUploader.Result(null,"另一项传输尚未退出，请稍后主动重试。")}){
                NativeLargeDropUploader.upload(files,ttl,downloads,password,totp,
                    {payload->nativeDeviceClient.createTransfer(payload)},
                    {transferEpoch.get()==epoch&&nativeDeviceClient.currentId()==device},
                    {done,total->runOnUiThread{if(transferCurrent(epoch))transferNotice=if(done==total)"分片已上传；正在提交并等待服务器确认就绪…" else "服务器已确认分片 $done / $total"}},
                    transferCheckpoint,device)
            }
            runOnUiThread{
                if(transferCurrent(epoch)&&nativeDeviceClient.currentId()==device){
                    transferBusy=false;transferNotice=result.notice
                    if(result.unauthorized){rejectNativeReadAuthorization();return@runOnUiThread}
                    if(result.link!=null){transferShare=result.link;nativePickedFiles=emptyList()}
                }
            }
        }
    }
    private fun resumeNativeUpload(){
        val device=nativeDeviceClient.currentId()?:return
        if(!unlocked||workspace!=MailWorkspace.ORDINARY||activeSection!=MailSection.TRANSFER||transferBusy||transferPrepared!=null)return
        transferBusy=true;transferShare="";transferNotice="正在核验本机暂存与服务器文件归属…"
        val epoch=transferEpoch.incrementAndGet()
        nativeTransferIo.execute{
            val allowed={transferEpoch.get()==epoch&&nativeDeviceClient.currentId()==device}
            var denied=false
            val result=NativeTransferCheckpointStore.exclusive({NativeLargeDropUploader.Result(null,"另一项传输尚未退出。")}){
                NativeLargeDropUploader.resume(transferCheckpoint,device,{record->
                    val response=nativeDeviceClient.fetch("/api/account/native-device/transfers/owned")
                    denied=response.status==401
                    if(allowed()&&response.status==200)NativeTransferReadPolicy.owned(response.value)?.singleOrNull{
                        it.id==record.id
                    }else null
                },allowed,{done,total->runOnUiThread{if(transferCurrent(epoch))transferNotice=if(done==total)"分片已核对；正在等待服务器最终确认…" else "服务器已确认分片 $done / $total"}})
            }
            runOnUiThread{
                if(transferCurrent(epoch)&&nativeDeviceClient.currentId()==device){
                    transferBusy=false;transferNotice=result.notice
                    if(denied){rejectNativeReadAuthorization();return@runOnUiThread}
                    if(result.link!=null){transferShare=result.link;nativePickedFiles=emptyList()}
                }
            }
        }
    }
    private fun purgeRevokedTransferCheckpoint(owner:String){
        // Queue behind any active transfer on this Activity, never delete a
        // different/new binding's slot. Revocation already invalidates the epoch.
        try{nativeTransferIo.execute{
            val cleaned=NativeTransferCheckpointStore.exclusive({false}){transferCheckpoint.clear(owner)}
            if(!cleaned)runOnUiThread{if(unlocked)transferNotice="旧设备暂存清理未完成；请在文件中心主动清理。"}
        }}catch(_:Exception){}
    }
    private fun discardNativeUploadCheckpoint(){
        val device=nativeDeviceClient.currentId()?:return
        if(!unlocked||workspace!=MailWorkspace.ORDINARY||activeSection!=MailSection.TRANSFER||transferBusy||transferPrepared!=null)return
        transferBusy=true;val epoch=transferEpoch.incrementAndGet()
        nativeTransferIo.execute{
            val result=NativeTransferCheckpointStore.exclusive({false}){
                transferEpoch.get()==epoch&&nativeDeviceClient.currentId()==device&&transferCheckpoint.clearAll()
            }
            runOnUiThread{if(transferCurrent(epoch)&&nativeDeviceClient.currentId()==device){
                transferBusy=false;transferNotice=if(result)"本机加密暂存已清理；服务器记录及额度未修改。" else "暂存清理未完成。"
            }}
        }
    }
    private fun clearReceiveCheckpoint(){
        if(!unlocked||activeSection!=MailSection.TRANSFER||transferBusy||transferPrepared!=null)return
        transferBusy=true
        val epoch=transferEpoch.incrementAndGet()
        nativeTransferIo.execute{
            val cleaned=NativeTransferCheckpointStore.exclusive({false}){
                transferEpoch.get()==epoch&&receiveCheckpoint.clearAll()
            }
            runOnUiThread{if(transferCurrent(epoch)){
                transferBusy=false;transferNotice=if(cleaned)"本机下载恢复材料已清理；不会退还服务器下载次数。" else "下载暂存清理未完成。"
            }}
        }
    }
    private fun prepareTransferReceive(){
        if(!unlocked||activeSection!=MailSection.TRANSFER||transferBusy||transferPrepared!=null)return
        val link=NativeLargeDropReceiver.parse(transferLink)
        if(link==null){transferNotice="只接受官方加密分享链接（完整包含 # 密钥）。";return}
        transferLink="";transferBusy=true;transferNotice="正在验证加密文件清单…"
        val epoch=transferEpoch.incrementAndGet()
        nativeTransferIo.execute{
            val p=NativeTransferCheckpointStore.exclusive({link.key.fill(0);null as NativeLargeDropReceiver.Prepared?}){
                try{NativeLargeDropReceiver.prepare(link,{transferEpoch.get()==epoch},receiveCheckpoint)}catch(_:Exception){null}
            }
            runOnUiThread{
                if(!transferCurrent(epoch)){
                    if(p!=null){p.wipe();try{nativeTransferIo.execute{NativeLargeDropReceiver.cancel(p)}}catch(_:Exception){}}
                    return@runOnUiThread
                }
                transferBusy=false
                if(p==null){transferNotice="无法打开分享或恢复暂存。请确认原完整链接；若无需旧下载，请主动清理下载暂存。";return@runOnUiThread}
                transferPrepared=p;transferFilename=p.manifest.name;transferSize=p.manifest.size
                transferNotice=if(p.manifest.entries.size>1)"已验证 ${p.manifest.entries.size} 个文件。选择 ZIP 保存位置后才下载。" else "清单已验证。选择保存位置后才下载。"
            }
        }
    }
    private val transferReceivePicker=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){ result->
        val uri=if(result.resultCode==android.app.Activity.RESULT_OK)result.data?.data else null
        val p=transferPrepared;transferPrepared=null
        val epoch=transferPickerEpoch
        documentPickerOutstanding=false
        val safe=pickerPending&&pickerReturnAllowed()
        pickerPending=false;pickerLaunchedAtMs=0L
        if(!safe||!transferCurrent(epoch)||uri==null||uri.scheme!="content"||p==null){
            if(p!=null){p.wipe();try{nativeTransferIo.execute{NativeLargeDropReceiver.cancel(p)}}catch(_:Exception){}}
            invalidateTransferReceive()
            if(!safe)lock()
            return@registerForActivityResult
        }
        transferBusy=true;transferNotice="下载并校验密文分片…"
        nativeTransferIo.execute{
            val ok=NativeTransferCheckpointStore.exclusive({NativeLargeDropReceiver.cancel(p);false}){
                NativeLargeDropReceiver.saveRecoverable(p,receiveCheckpoint,{transferEpoch.get()==epoch},{done,total->
                    runOnUiThread{if(transferCurrent(epoch))transferNotice="已验证分片 $done / $total"}
                },{contentResolver.openOutputStream(uri,"w")})
            }
            runOnUiThread{
                if(transferCurrent(epoch)){
                    transferBusy=false;transferFilename="";transferSize=0L
                    transferNotice=if(ok)"文件已保存，分片完整性核验通过。" else "下载或保存未完成。若完整密文已暂存，10 分钟内重新粘贴原链接并选择保存位置；不会自动创建新租约。请检查目标文件是否不完整。"
                }
            }
        }
    }
    private fun chooseTransferDestination(){
        val p=transferPrepared?:return
        if(transferBusy||pickerPending||documentPickerOutstanding||!unlocked||activeSection!=MailSection.TRANSFER)return
        transferPickerEpoch=transferEpoch.get();transferBusy=true;documentPickerOutstanding=true;pickerPending=true
        pickerLaunchedAtMs=SystemClock.elapsedRealtime()
        try{
            val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(if(p.manifest.entries.size>1)"application/zip" else "application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE,p.manifest.name)
            transferReceivePicker.launch(intent)
        }catch(_:Exception){
            documentPickerOutstanding=false;pickerPending=false;pickerLaunchedAtMs=0L
            invalidateTransferReceive();transferNotice="无法打开系统保存选择器。"
        }
    }
    private var activeSection by mutableStateOf(MailSection.INBOX)
    private var workspace by mutableStateOf(MailWorkspace.ORDINARY)
    // Only a presentation preference. Never treat the stored value as admin authorization.
    private val workspacePrefs by lazy { getSharedPreferences("orbit_workspace_v1",MODE_PRIVATE) }
    private var resumeOrbitEntry by mutableStateOf(false)
    private val adminRestoreGeneration=AtomicLong(0)
    private var adminRestoreChecking by mutableStateOf(false)
    // These timestamps only live in this Activity's RAM. Never persist them as
    // proof of admin login. They merely allow a brief biometric-only return.
    private var adminLastServerVerifiedAtMs = 0L
    private var adminFastResumeBackgroundAtMs = 0L
    // Same-process, bounded, non-persistent grace. FLAG_SECURE hides recent-task
    // previews; a screen-off event always invalidates the grace immediately.
    private var adminBriefAwayAtMs = 0L
    private val adminBriefAwayHandler = Handler(Looper.getMainLooper())
    private val adminBriefAwayExpiry = Runnable {
        if (adminBriefAwayAtMs != 0L) lock()
    }
    private val adminScreenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && adminBriefAwayAtMs != 0L) lock()
            if (intent?.action == Intent.ACTION_SCREEN_OFF && showRepi) lock()
        }
    }
    private fun clearAdminBriefAway() {
        adminBriefAwayAtMs = 0L
        adminBriefAwayHandler.removeCallbacks(adminBriefAwayExpiry)
    }
    private fun adminDeviceAvailable(): Boolean =
        !(getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceLocked &&
            (getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
    // Presentation-only; does not affect ordinary/admin authentication or browser sessions.
    private var workspaceSwitcherExpanded by mutableStateOf(false)
    private val glyphClient by lazy { NativeGlyphClient() }
    private val glyphIo = Executors.newSingleThreadExecutor()
    private val glyphGeneration = AtomicLong(0)
    private var glyphSnapshot by mutableStateOf<NativeGlyphSnapshot?>(null)
    private val adminGlyphGeneration=AtomicLong(0)
    private var adminGlyphSnapshot by mutableStateOf<NativeGlyphSnapshot?>(null)
    private var adminGlyphBusy by mutableStateOf(false)
    private var adminGlyphError by mutableStateOf("")
    private var adminGlyphDrawId by mutableStateOf(UUID.randomUUID().toString())
    private var adminGlyphBuyTarget by mutableStateOf<NativeGlyphItem?>(null)
    private var glyphBusy by mutableStateOf(false)
    private var glyphSiteSession by mutableStateOf(false)
    private var glyphError by mutableStateOf("")
    private var glyphNotice by mutableStateOf("")
    private var glyphTab by mutableStateOf("图鉴")
    private var glyphSearch by mutableStateOf("")
    private var glyphScope by mutableStateOf("全部")
    private var glyphDrawId by mutableStateOf(UUID.randomUUID().toString())
    private var glyphBuyTarget by mutableStateOf<NativeGlyphItem?>(null)
    private var previousWebSection = MailSection.INBOX
    private val sectionBrowsers = mutableMapOf<MailSection,WebView>()

    /**
     * Release only selected, optional first-party HTML renderers.
     * Native Compose state, Android Keystore grants and website cookies persist.
     * Inactive views are not discarded on normal tab switches.
     */
    private fun disposeRetainedBrowsers(keys: Set<MailSection>) {
        if(keys.isEmpty() || pickerPending) return
        val disposed=keys.mapNotNull { key ->
            sectionBrowsers.remove(key)?.let { key to it }
        }
        for((key, web) in disposed) {
            try {
                web.stopLoading()
                web.onPause()
                (web.parent as? ViewGroup)?.removeView(web)
                web.removeAllViews()
                web.destroy()
            } catch (_: RuntimeException) {
                // Disposal is best effort; a renderer may have already exited.
            }
            if(key==MailSection.INBOX && !nativeDeviceClient.isBound()) {
                // In this mode the old website bridge was the only source.
                // Its snapshot is not proof of a still-active document.
                nativeInbox=null
                nativeMailDetail=null
                pendingNativeMessageId=null
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // API 34+ mostly sends UI_HIDDEN. Never force a refresh while the
        // foreground user is reading or an SAF picker owns the WebView.
        disposeRetainedBrowsers(OrbitWebMemoryPolicy.releaseOnTrim(
            level=level,unlocked=unlocked,pickerPending=pickerPending,
            active=activeSection,retained=sectionBrowsers.keys.toSet()))
    }
    private val browser: WebView? get() = sectionBrowsers[BrowserSessionRouting.key(activeSection)]
    private fun publicWebView(): WebView? = sectionBrowsers[MailSection.INBOX]
    private var pendingTransferUrl: String? = null
    private var pendingPublicUrl: String? = null
    private var pendingFileCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private var allowMultipleFiles = false
    private var webFileOwner: WebView? = null
    private var webFileSourceUrl: String? = null
    private var documentPickerOutstanding = false
    private var pickerPending = false
    private var pickerLaunchedAtMs = 0L
    private val notificationChannelId = "orbit_mail_notice"
    private var lastNewMailNoticeAtMs = 0L
    private var backgroundPushOptIn by mutableStateOf(false)
    // Persist a pending server revocation across app restarts; never silently re-enable push.
    private var backgroundPushRevokePending by mutableStateOf(false)
    private var backgroundPushStatus by mutableStateOf("未启用")
    private var lastPushAttemptAtMs = 0L
    private var lastNativeSnapshotRequestAtMs = 0L

    private lateinit var biometricPrompt: BiometricPrompt
    private var initialUnlockPending = false
    private var unlockPromptActive by mutableStateOf(false)

    // Native SAF picker is local-only until a first-party, account-authorized,
    // client-side encrypted file transfer protocol is accepted and deployed.
    private val nativeFilePicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            documentPickerOutstanding = false
            val safeReturn = pickerPending && pickerReturnAllowed()
            pickerPending = false
            pickerLaunchedAtMs = 0L
            if (!unlocked || !safeReturn) {
                lock()
                return@registerForActivityResult
            }
            nativePickedFiles = uris.take(10).mapNotNull { uri ->
                try {
                    if (uri.scheme != "content") return@mapNotNull null
                    var name = "未命名文件"
                    var size = -1L
                    contentResolver.query(uri, arrayOf(
                        android.provider.OpenableColumns.DISPLAY_NAME,
                        android.provider.OpenableColumns.SIZE
                    ), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(
                                android.provider.OpenableColumns.DISPLAY_NAME)
                            val sizeIndex = cursor.getColumnIndex(
                                android.provider.OpenableColumns.SIZE)
                            if (nameIndex >= 0) name = cursor.getString(nameIndex)
                                ?.take(160) ?: name
                            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex))
                                size = cursor.getLong(sizeIndex).coerceAtLeast(0L)
                        }
                    }
                    NativeSelectedFile(uri, name, size)
                } catch (_: Exception) { null }
            }
        }

    private fun invalidateAttachmentSave() {
        attachmentSaveEpoch.incrementAndGet()
        pendingAttachmentSave=null
        attachmentSaving=false
    }

    private val nativeAttachmentPicker =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val request=pendingAttachmentSave
            pendingAttachmentSave=null
            documentPickerOutstanding=false
            val safe=pickerPending&&pickerReturnAllowed()
            pickerPending=false;pickerLaunchedAtMs=0L
            if(!safe||!unlocked){lock();return@registerForActivityResult}
            if(uri==null||uri.scheme!="content"||request==null||!attachmentCurrent(request)){
                invalidateAttachmentSave()
                return@registerForActivityResult
            }
            privateMailIo.execute {
                val response=nativeDeviceClient.fetch("/api/account/native-device/mailboxes/${request.mailbox}/messages/${request.message}/attachments/${request.file.id}")
                val bytes=if(response.status==200)NativeAttachmentPolicy.payload(response.value,request.mailbox,request.message,request.file) else null
                runOnUiThread {
                    if(!attachmentCurrent(request)){bytes?.fill(0);return@runOnUiThread}
                    if(response.status==401){bytes?.fill(0);invalidateAttachmentSave();rejectNativeReadAuthorization();return@runOnUiThread}
                    if(bytes==null){invalidateAttachmentSave();message="附件未获有效服务器响应；所选位置可能已创建空文件。";return@runOnUiThread}
                    privateMailIo.execute {
                        val ok=try {
                            if(!attachmentWriteAllowed(request))false else {
                                val output=contentResolver.openOutputStream(uri,"w")
                                if(output==null)false else {
                                    output.use { out->
                                        var offset=0
                                        while(offset<bytes.size){
                                            if(!attachmentWriteAllowed(request))throw java.io.IOException("CANCELLED")
                                            val count=minOf(8192,bytes.size-offset)
                                            out.write(bytes,offset,count);offset+=count
                                        }
                                        if(!attachmentWriteAllowed(request))throw java.io.IOException("CANCELLED")
                                        out.flush()
                                    }
                                    // Closing successfully is part of completion.
                                    attachmentWriteAllowed(request)
                                }
                            }
                        }catch(_:Exception){false}finally{bytes.fill(0)}
                        runOnUiThread {
                            if(attachmentCurrent(request)){
                                invalidateAttachmentSave()
                                message=if(ok)"附件已保存至所选位置，请自行核实文件安全。" else "保存未完成，目标位置可能有不完整文件。"
                            }
                        }
                    }
                }
            }
        }

    // Worker threads check atomic epochs, not Compose mutable state.
    private fun attachmentWriteAllowed(request:AttachmentSave):Boolean =
        attachmentSaveEpoch.get()==request.saveEpoch &&
            ordinaryReadGeneration.get()==request.generation &&
            nativeDeviceClient.currentId()==request.device

    private fun attachmentCurrent(request:AttachmentSave):Boolean =
        unlocked && workspace==MailWorkspace.ORDINARY && activeSection==MailSection.INBOX &&
            showNativeMail && nativeApiActive && attachmentWriteAllowed(request) &&
            nativeMailDetail?.mailboxId==request.mailbox && nativeMailDetail?.id==request.message

    private fun saveNativeAttachment(detail:NativeMailDetail,file:NativeAttachment){
        val device=nativeDeviceClient.currentId()?:return
        if(attachmentSaving||pickerPending||documentPickerOutstanding)return
        val request=AttachmentSave(detail.mailboxId,detail.id,device,ordinaryReadGeneration.get(),attachmentSaveEpoch.incrementAndGet(),file)
        if(!attachmentCurrent(request))return
        attachmentSaving=true
        pendingAttachmentSave=request;documentPickerOutstanding=true;pickerPending=true
        pickerLaunchedAtMs=SystemClock.elapsedRealtime()
        try{nativeAttachmentPicker.launch(file.name)}catch(_:Exception){
            invalidateAttachmentSave();documentPickerOutstanding=false;pickerPending=false;pickerLaunchedAtMs=0L
            message="无法打开系统保存选择器。"
        }
    }

    private val privateMailFilePicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            documentPickerOutstanding = false
            val safeReturn = pickerPending && pickerReturnAllowed()
            pickerPending = false
            pickerLaunchedAtMs = 0L
            if (!unlocked || !safeReturn) {
                lock()
                return@registerForActivityResult
            }
            privateMailFiles = uris.take(3).mapNotNull { uri ->
                try {
                    if (uri.scheme != "content") return@mapNotNull null
                    var name = "attachment"
                    var size = -1L
                    contentResolver.query(uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME,
                            android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val n = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            val s = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                            if (n >= 0) name = cursor.getString(n)?.take(120) ?: name
                            if (s >= 0 && !cursor.isNull(s)) size = cursor.getLong(s)
                        }
                    }
                    if (size > 5L * 1024 * 1024) null
                    else NativeSelectedFile(uri,name,size)
                } catch (_: Exception) { null }
            }
        }

    private val pushPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && nativeDeviceClient.isBound() &&
                BackgroundPushConsent.mayEnable(backgroundPushRevokePending)) {
                setPushOptIn(true)
                tryRegisterPush()
            } else backgroundPushStatus = if (backgroundPushRevokePending)
                "服务器撤销尚未确认，不能重新开启推送。"
                else "未授予通知权限，设备未登记。"
        }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed) sendTestNotification()
            else message = "系统未授权通知；不会发送任何邮件内容。"
        }

    /** Only the Android system document picker receives a bounded lock exception. */
    private fun launchNativeDocumentPicker(privateSender: Boolean) {
        if (!unlocked || pickerPending || documentPickerOutstanding) return
        documentPickerOutstanding = true
        pickerPending = true
        pickerLaunchedAtMs = SystemClock.elapsedRealtime()
        try {
            if (privateSender) privateMailFilePicker.launch(arrayOf("*/*"))
            else nativeFilePicker.launch(arrayOf("*/*"))
        } catch (_: Exception) {
            documentPickerOutstanding = false
            pickerPending = false
            pickerLaunchedAtMs = 0L
            message = "系统文件选择器未能启动，未读取或上传任何文件。"
        }
    }

    private fun pickerReturnAllowed(): Boolean {
        val locked = (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceLocked
        return PickerReturnPolicy.canResumeWithoutUnlock(
            pickerLaunchedAtMs, SystemClock.elapsedRealtime(), locked
        )
    }

    private val singleFilePicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { selected ->
            finishFilePick(listOfNotNull(selected))
        }

    private val multipleFilePicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { selected ->
            finishFilePick(selected)
        }

    private fun cancelWebFileSelection() {
        val callback = pendingFileCallback
        pendingFileCallback = null
        webFileOwner = null
        webFileSourceUrl = null
        callback?.onReceiveValue(null)
    }

    private fun finishFilePick(selected: List<Uri>) {
        documentPickerOutstanding = false
        val safeReturn = pickerPending && pickerReturnAllowed()
        pickerPending = false
        pickerLaunchedAtMs = 0L
        val owner = webFileOwner
        val source = webFileSourceUrl
        if (!safeReturn || !unlocked || owner == null || owner !== browser ||
            source == null || owner.url != source || !AdminUrlPolicy.isTrustedMainFrame(source)) {
            cancelWebFileSelection()
            lock()
            return
        }
        val callback = pendingFileCallback ?: return
        pendingFileCallback = null
        webFileOwner = null
        webFileSourceUrl = null
        val accepted = selected.filter { it.scheme == "content" }
            .take(if (allowMultipleFiles) 10 else 1).toTypedArray()
        callback.onReceiveValue(accepted.takeIf { it.isNotEmpty() })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initialUnlockPending = savedInstanceState == null
        resumeOrbitEntry = workspacePrefs.getBoolean("resume_orbit_entry", false)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false)
        ContextCompat.registerReceiver(this, adminScreenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        createNotificationChannel()
        avenqirAutoCheck = avenqirStatusPrefs.getBoolean("enabled", false)
        appearanceMode=OrbitAppearanceMode.parse(
            getSharedPreferences("orbit_appearance_v1",MODE_PRIVATE)
                .getString("mode",OrbitAppearanceMode.SYSTEM.name))
        if(workspacePrefs.getString("last_workspace","auto")=="admin") {
            workspace=MailWorkspace.ADMIN
            activeSection=MailSection.ADMIN
        }
        val pushPrefs = getSharedPreferences("orbit_push",MODE_PRIVATE)
        backgroundPushRevokePending = pushPrefs.getBoolean("revoke_pending",false)
        backgroundPushOptIn = pushPrefs.getBoolean("opt_in",false)
        if (backgroundPushRevokePending) setPushOptIn(false)
        backgroundPushStatus = if (backgroundPushRevokePending)
            "本机数据推送已关闭，服务器撤销尚未确认。"
            else if (backgroundPushOptIn) "已授权，等待服务器确认" else "未启用"

        biometricPrompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlockPromptActive = false
                    unlocked = true
                    message = ""
                    refreshAvenqirPublicStatus()
                    val now = SystemClock.elapsedRealtime()
                    val deviceLocked = (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceLocked
                    val fastAdminReturn = AdminFastResumePolicy.allowed(adminLastServerVerifiedAtMs,
                            adminFastResumeBackgroundAtMs, now, deviceLocked)
                    // A ticket is single-use and never survives the next unlock.
                    adminFastResumeBackgroundAtMs = 0L
                    showProductChooser = !fastAdminReturn
                    if (fastAdminReturn) {
                        // No persisted role or password is trusted. This same
                        // process had server-confirmed admin rights before lock.
                        // The lock already cleared sensitive rows and details.
                        workspace = MailWorkspace.ADMIN
                        activeSection = MailSection.ADMIN
                        showNativeToolsPanel = true
                        adminAuthenticated = false
                        adminSessionUnknown = true
                        browser?.resumeTimers()
                        browser?.onResume()
                        // Return directly to the administrator workspace, but grant
                        // no administrator capabilities before a fresh server check.
                        refreshNativeAdmin()
                        tryRegisterPush()
                    }
                    if (showProductChooser && resumeOrbitEntry &&
                        workspacePrefs.getString("last_product", "") == "orbit") {
                        selectOrbitMail()
                    }
                 }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    unlockPromptActive = false
                    unlocked = false
                    message = "未解锁：请重新验证设备身份。"
                }

                override fun onAuthenticationFailed() {
                    message = "验证未通过，请使用已录入的生物识别或锁屏凭据。"
                }
            }
        )

        setContent {
            OrbitMailTheme(appearanceMode) {
                Surface(modifier = Modifier.fillMaxSize(),
                    color=MaterialTheme.colorScheme.background) {
                    if (unlocked && showRepi) {
                        if(repiPrivatePanel)RepiPrivatePanel(repiApiUi,::hideRepiPrivatePanel,::repiLogin,::repiQuota,::repiResearch,::repiTokenResearch,::repiSecResearch,::repiCpuResults,::repiLogout,repiPasswordInput,{repiPasswordInput=it},repiVaultBusy,repiVaultNotice,::chooseRepiVault,::repiJob,::repiJobReport,::repiJobHistory,::repiReadJob,::repiUploadDataset,::repiAuto,::repiCampaign,::repiHistoryBudget,::repiOfflineStatus,repiImportedOffline?.takeIf{repiApi.signedIn()&&it.first==repiApi.epoch()}?.second?.offline,::importRepiOfflineStatus,{repiImportedOffline=repiImportedOffline?.let{it.first to it.second.copy(offline=null)}},repiForeground,repiTrustExpiry,::repiEnrollTrust,::repiTrustedLogin,::repiRevokeTrust,::repiForgetTrust,::repiStressStatus,::repiPasskey,importedBybit=repiImportedOffline?.takeIf{repiApi.signedIn()&&it.first==repiApi.epoch()}?.second?.bybit,onClearBybit={repiImportedOffline=repiImportedOffline?.let{it.first to it.second.copy(bybit=null)}})
                        else {
                            RepiNativeScreen(appearanceMode,repiNotice,repiReports,::closeRepi,::importRepiReports,::clearRepiReports,::chooseAppearanceMode,::showRepiPrivatePanel,repiPaperRuns,::recordRepiPaper,::exportRepiPaper,::clearRepiPaper,repiPaperControl,::reviewRepiPaper,::promoteRepiPaper,::rollbackRepiPaper,repiImportedCheckpoints,::importRepiCheckpoint,::restoreRepiCheckpoint,::dismissRepiCheckpoint)
                            // Do not unsecure a window during composition, before the research frame is submitted.
                            val researchView=androidx.compose.ui.platform.LocalView.current
                            androidx.compose.runtime.DisposableEffect(researchView){
                                var active=true
                                val observer=researchView.viewTreeObserver
                                val committed=Runnable{
                                    researchView.postOnAnimation{
                                        if(active&&unlocked&&showRepi&&!repiPrivatePanel){
                                            repiRendered=true
                                            updateRepiCapture()
                                        }
                                    }
                                }
                                if(Build.VERSION.SDK_INT>=29&&researchView.isHardwareAccelerated&&observer.isAlive){
                                    observer.registerFrameCommitCallback(committed)
                                    researchView.invalidate()
                                }
                                onDispose{
                                    active=false
                                    repiRendered=false
                                    if(Build.VERSION.SDK_INT>=29&&observer.isAlive)
                                        observer.unregisterFrameCommitCallback(committed)
                                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                                }
                            }
                        }
                    }
                    else if (unlocked && showProductChooser) DestinationChooser()
                    else if (unlocked && adminRestoreChecking) AdminRestoreScreen()
                    else if (unlocked) AdminScreen() else LockScreen()
                }
            }
        }
    }

    /** Selecting a destination is not an authentication shortcut. */
    private fun selectOrbitMail() {
        if (!unlocked) return
        showProductChooser = false
        workspacePrefs.edit().putString("last_product", "orbit").apply()
        browser?.resumeTimers()
        browser?.onResume()
        restoreWorkspaceAfterUnlock() // Retains server admin/session verification.
        tryRegisterPush()
    }

    private fun selectAvenqir() {
        if (!unlocked) return
        // AVENQIR never triggers ordinary/admin account restoration.
        workspacePrefs.edit().remove("last_product").apply()
        showProductChooser = true
        openAvenqirTools()
    }

    @Composable
    private fun DestinationChooser() {
        // Two actions, one screen. No scrolling, social feed, or eager mail restore.
        BackHandler { lock() }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("⬡", style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text("选择工作区", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text("已通过设备验证 · 请选择要使用的功能",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Card(
                modifier = Modifier.fillMaxWidth().clickable { selectOrbitMail() },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        Modifier.size(46.dp).background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            CircleShape
                        ), contentAlignment = Alignment.Center
                    ) {
                        Text("✉", style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Orbit Mail", style = MaterialTheme.typography.titleLarge)
                        Text("邮箱 · 收件 · 管理",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text("›", style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth().clickable { selectAvenqir() },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        Modifier.size(46.dp).background(
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                            CircleShape
                        ), contentAlignment = Alignment.Center
                    ) {
                        Text("⌘", style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.secondary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("AVENQIR", style = MaterialTheme.typography.titleLarge)
                        Text("网站 · 浏览器安全标签页 · 后台",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(avenqirStatusLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("›", style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(modifier=Modifier.fillMaxWidth().clickable { selectRepi() },
                colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.secondaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("REPI Research",style=MaterialTheme.typography.titleLarge)
                        Text("市场 · 自选 · 图表 · 估值与回测",style=MaterialTheme.typography.bodySmall)
                    }
                    Text("›",style=MaterialTheme.typography.headlineMedium)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = ::selectAvenqirBrowser) { Text("选择浏览器") }
                TextButton(onClick = ::openAvenqirCompatibility) { Text("兼容模式") }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = avenqirAutoCheck, onCheckedChange = ::updateAvenqirAutoCheck)
                Column(Modifier.weight(1f)) {
                    Text("启动时自动检查公开目录状态", style = MaterialTheme.typography.bodySmall)
                    Text("仅检查网络状态，不影响网站搜索；解锁后五分钟内不重复。", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("各工作区独立授权，互不共享账号数据",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = resumeOrbitEntry, onCheckedChange = ::updateResumeOrbitPreference)
                Text("下次验证后直接进入 Orbit Mail", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = ::lock) { Text("立即锁定") }
        }
    }

    private fun updateResumeOrbitPreference(enabled: Boolean) {
        resumeOrbitEntry = enabled
        workspacePrefs.edit().putBoolean("resume_orbit_entry", enabled).apply()
    }

    private fun requestUnlock() {
        if (unlocked || unlockPromptActive || isFinishing || isDestroyed) return
        initialUnlockPending = false
        val available = BiometricManager.from(this).canAuthenticate(authenticators)
        if (available != BiometricManager.BIOMETRIC_SUCCESS) {
            message = "当前设备尚不能安全验证身份。请先设置屏幕锁定。"
            return
        }
        val prompt = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁 Orbit Mail / AVENQIR")
            .setSubtitle("指纹、其他强生物识别或设备锁屏凭据")
            .setAllowedAuthenticators(authenticators)
            .build()
        unlockPromptActive = true
        try {
            biometricPrompt.authenticate(prompt)
        } catch (_: IllegalStateException) {
            unlockPromptActive = false
            message = "暂时无法打开系统验证，请重试。"
        }
    }

    /** On first use, probe the FIRST-PARTY admin session before choosing UI.
     * A valid cookie must be verified by the Worker; unverified devices get
     * the ordinary inbox and cannot see cached administrator data.
     */
    private fun restoreWorkspaceAfterUnlock() {
        when(workspacePrefs.getString("last_workspace","auto")) {
            "admin" -> {
                workspace=MailWorkspace.ADMIN
                activeSection=MailSection.ADMIN
                showNativeToolsPanel=true
                refreshNativeAdmin()
            }
            "ordinary" -> resumeOrdinaryAfterUnlock()
            else -> {
                adminRestoreChecking=true
                val generation=adminRestoreGeneration.incrementAndGet()
                val epoch=nativeAdminClient.requestEpoch()
                adminReadIo.execute {
                    val response=nativeAdminClient.get("/api/admin/status",epoch)
                    val verified=response.status==200 &&
                        response.value?.optBoolean("authenticated")==true
                    runOnUiThread {
                        if(!unlocked || adminRestoreGeneration.get()!=generation ||
                            !adminRestoreChecking)return@runOnUiThread
                        adminRestoreChecking=false
                        if(verified) {
                            workspace=MailWorkspace.ADMIN
                            activeSection=MailSection.ADMIN
                            showNativeToolsPanel=true
                            refreshNativeAdmin()
                        } else resumeOrdinaryAfterUnlock()
                    }
                }
            }
        }
    }

    private fun resumeOrdinaryAfterUnlock() {
        workspace=MailWorkspace.ORDINARY
        activeSection=MailSection.INBOX
        if(nativeDeviceClient.isBound())refreshNativeApiIfNeeded()
        else requestMissingNativeSnapshot()
    }

    @Composable
    private fun AdminRestoreScreen() {
        Column(modifier=Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.Center) {
            Text("正在确认管理员工作区",style=MaterialTheme.typography.titleMedium)
            Text("只验证现有会话，不重新登录或加载普通邮箱。",
                style=MaterialTheme.typography.bodySmall)
            TextButton(onClick={
                adminRestoreGeneration.incrementAndGet()
                adminRestoreChecking=false
                workspacePrefs.edit().putString("last_workspace","ordinary").apply()
                resumeOrdinaryAfterUnlock()
            }) {Text("直接进入普通邮箱")}
        }
    }

    @Composable
    private fun LockScreen() {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Orbit Mail", style = MaterialTheme.typography.headlineLarge)
            Spacer(modifier = Modifier.padding(8.dp))
            Text("本机解锁不代替网站的账号密码和双重验证。")
            Spacer(modifier = Modifier.padding(10.dp))
            Button(onClick = ::requestUnlock, enabled = !unlockPromptActive) { Text("使用指纹 / 锁屏密码解锁") }
            OutlinedButton(onClick = {
                try {
                    startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    message = "无法打开系统安全设置。"
                }
            }) { Text("系统锁屏设置") }
            Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }

    private fun isCurrentPublicMailDocument(): Boolean =
        publicWebView()?.url?.let { url ->
            try {
                val parsed = java.net.URI(url)
                AdminUrlPolicy.isTrustedMainFrame(url) &&
                    parsed.path == "/" && parsed.rawQuery.orEmpty().split("&").contains("orbit_app=android")
            } catch (_: Exception) { false }
        } ?: false

    /**
     * Switching workspaces only changes navigation presentation. It NEVER
     * promotes an ordinary device grant to administrator access.
     */
    private fun refreshNativeGlyphs() {
        if (!unlocked || glyphBusy) return
        val generation = glyphGeneration.incrementAndGet()
        val epoch = glyphClient.epoch()
        glyphBusy = true
        glyphError = ""
        glyphIo.execute {
            // No CookieManager reads during Compose rendering.
            val ordinarySiteSession = glyphClient.hasOrdinarySiteSession()
            fun readGlyph(suffix: String): NativeGlyphClient.Reply {
                if(nativeDeviceClient.isBound()) {
                    // Keystore-bound P-256 account data first. Native-device
                    // glyph reads are in the guarded Worker PR, not production
                    // until its security acceptance gate is approved.
                    val native=nativeDeviceClient.fetch(
                        "/api/account/native-device/glyphs/$suffix")
                    if(native.status==200)
                        return NativeGlyphClient.Reply(native.status,native.value,native.error)
                    if(native.status !in setOf(404,503) ||
                        !ordinarySiteSession)
                        return NativeGlyphClient.Reply(native.status,native.value,native.error)
                }
                return glyphClient.get("/api/lucky-glyphs/$suffix",epoch)
            }
            val status = readGlyph("status")
            val collections = if(status.status == 200)
                readGlyph("collections") else null
            val parsed = if(status.status == 200 && status.value != null)
                try { NativeGlyphModels.read(
                    status.value,collections?.value?.takeIf{collections.status==200})
                } catch(_:Exception) { null } else null
            runOnUiThread {
                if (!unlocked || glyphGeneration.get() != generation) return@runOnUiThread
                glyphBusy = false
                glyphSiteSession = ordinarySiteSession
                if(parsed != null) {
                    glyphSnapshot = parsed
                    glyphError = if(collections?.status==200) "" else
                        "常规字符已同步，节日收藏接口暂不可用。"
                } else {
                    glyphSnapshot = null
                    glyphError = if(status.error == "ORDINARY_SITE_SESSION_REQUIRED")
                        "字符装扮目前要求普通账号的网站会话。" +
                        "已有原生设备授权不等于字符 API 已授权；需先完成服务端原生权限桥接。" 
                        else "字符状态读取失败：HTTP ${status.status} / " +
                            (status.error ?: "UNKNOWN")
                }
            }
        }
    }

    private fun performNativeGlyphAction(action: String, item: NativeGlyphItem?=null) {
        if (!unlocked || glyphBusy || glyphSnapshot==null) return
        val request: Pair<String, JSONObject> = when(action) {
            "checkin" -> "/api/lucky-glyphs/checkin" to JSONObject()
            "draw" -> "/api/lucky-glyphs/draw" to
                JSONObject().put("idempotency_key",glyphDrawId)
            "equip" -> {
                if(item==null || !item.owned || !NativeGlyphModels.validId(item.id)) return
                "/api/lucky-glyphs/equip" to JSONObject().put("glyph_id",item.id)
            }
            "unequip" -> "/api/lucky-glyphs/equip" to JSONObject().put("glyph_id",JSONObject.NULL)
            "buy" -> {
                if(item==null || !NativeGlyphModels.validId(item.id) ||
                    item.owned || item.price <= 0) return
                "/api/lucky-glyphs/shop/buy" to JSONObject().put("glyph_id",item.id)
            }
            else -> return
        }
        val generation=glyphGeneration.incrementAndGet()
        val epoch=glyphClient.epoch()
        glyphBusy=true
        glyphError=""
        glyphNotice=""
        glyphIo.execute {
            val reply=glyphClient.post(request.first,request.second,epoch)
            runOnUiThread {
                if(!unlocked || glyphGeneration.get()!=generation)return@runOnUiThread
                glyphBusy=false
                if(reply.status==200 && reply.value?.has("catalog")==true) {
                    glyphNotice = when(action) {
                        "checkin" -> "已向服务器核实今日签到状态。"
                        "draw" -> "抽取已由服务器确认，图鉴更新中。"
                        "equip","unequip" -> "佩戴已保存。"
                        else -> "今日商店兑换已确认。"
                    }
                    if(action=="draw") glyphDrawId=UUID.randomUUID().toString()
                    if(action=="buy") glyphBuyTarget=null
                    refreshNativeGlyphs()
                } else {
                    glyphError="操作未获服务器确认：HTTP ${reply.status} / " +
                        (reply.error ?: "UNKNOWN") +
                        "。未改变本地图鉴或余额。"
                    if(reply.status==401)glyphSnapshot=null
                }
            }
        }
    }

    @Composable
    private fun NativeGlyphContent() {
        val data=glyphSnapshot
        Column(modifier=Modifier.fillMaxSize()) {
            Row(modifier=Modifier.fillMaxWidth()
                .padding(horizontal=16.dp,vertical=12.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(modifier=Modifier.weight(1f)) {
                    Text("幸运字符 · 装扮",style=MaterialTheme.typography.headlineSmall)
                    Text("普通账号收藏 · 原生 Android 图鉴",
                        color=MaterialTheme.colorScheme.onSurfaceVariant,
                        style=MaterialTheme.typography.labelSmall)
                }
                TextButton(enabled=!glyphBusy,onClick=::refreshNativeGlyphs) {
                    Icon(painterResource(R.drawable.ic_refresh),contentDescription="刷新")
                    Text("刷新")
                }
            }
            if(glyphError.isNotBlank())
                Text(glyphError,modifier=Modifier.padding(horizontal=16.dp),
                    color=MaterialTheme.colorScheme.error,
                    style=MaterialTheme.typography.bodySmall)
            if(glyphNotice.isNotBlank())
                Text(glyphNotice,modifier=Modifier.padding(horizontal=16.dp),
                    color=MaterialTheme.colorScheme.primary,
                    style=MaterialTheme.typography.bodySmall)
            if(data!=null && !glyphSiteSession)
                Text("原生设备授权当前仅支持读取装扮图鉴；" +
                    "签到、抽取和兑换需由服务端扩展签名交易协议后开放。",
                    modifier=Modifier.padding(horizontal=16.dp,vertical=4.dp),
                    style=MaterialTheme.typography.bodySmall,
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(data==null) {
                Column(modifier=Modifier.fillMaxSize().padding(20.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.Center) {
                    Box(modifier=Modifier.size(96.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer,CircleShape),
                        contentAlignment=Alignment.Center) {
                        Text("✦",style=MaterialTheme.typography.displayMedium)
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(if(glyphBusy) "正在同步字符图鉴…"
                        else "无法读取普通账号的装扮资料",
                        style=MaterialTheme.typography.titleMedium)
                    Text("账号字符、积分和装扮属于普通账号，不能借用管理员身份。",
                        style=MaterialTheme.typography.bodySmall,
                        modifier=Modifier.padding(vertical=10.dp))
                    Button(onClick=::refreshNativeGlyphs,enabled=!glyphBusy) {
                        Text("重新同步")
                    }
                }
            } else {
                Card(modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=5.dp)) {
                    Column(modifier=Modifier.padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Row(modifier=Modifier.fillMaxWidth(),
                            horizontalArrangement=Arrangement.SpaceBetween) {
                            Column {
                                Text("当前佩戴",style=MaterialTheme.typography.labelSmall)
                                Text(data.equipped?.let{
                                    it.symbol+" "+it.name
                                } ?: "未佩戴字符",style=MaterialTheme.typography.titleLarge)
                            }
                            Box(modifier=Modifier.size(54.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer,CircleShape),
                                contentAlignment=Alignment.Center) {
                                Text(data.equipped?.symbol?.ifBlank { "✦" } ?: "✦",
                                    style=MaterialTheme.typography.headlineMedium)
                            }
                        }
                        Text("已收集 ${data.owned}/${data.total}  ·  ${data.points} 积分  ·  ${data.streak} 天连续",
                            style=MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(onClick={performNativeGlyphAction("checkin")},
                                enabled=!glyphBusy && !data.checkedIn &&
                                    glyphSiteSession) {
                                Text(if(data.checkedIn) "今日已签到" else "每日签到")
                            }
                            OutlinedButton(onClick={performNativeGlyphAction("draw")},
                                enabled=!glyphBusy && data.draws>0 &&
                                    glyphSiteSession) {
                                Text("抽取 · ${data.draws} 次")
                            }
                        }
                    }
                }
                Row(modifier=Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal=10.dp,vertical=7.dp),
                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("图鉴","每日商店","节日收藏","主题套组").forEach { name ->
                        OutlinedButton(onClick={glyphTab=name}) {
                            Text((if(glyphTab==name) "✓ " else "")+name)
                        }
                    }
                }
                if(glyphTab=="图鉴") {
                    OutlinedTextField(value=glyphSearch,
                        onValueChange={glyphSearch=it.take(100)},
                        label={Text("搜索字符、系列或稀有度")},
                        singleLine=true,
                        modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp))
                    Row(modifier=Modifier.horizontalScroll(rememberScrollState())
                        .padding(horizontal=12.dp,vertical=5.dp),
                        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        listOf("全部","已拥有","普通","稀有","史诗","传说").forEach{scope->
                            OutlinedButton(onClick={glyphScope=scope}) {
                                Text((if(glyphScope==scope) "✓ " else "")+scope)
                            }
                        }
                    }
                }
                val glyphItems = if(glyphTab=="每日商店") data.shop else data.catalog
                val rarityLabels=mapOf("common" to "普通","rare" to "稀有",
                    "epic" to "史诗","legendary" to "传说")
                val filtered=if(glyphTab=="图鉴")glyphItems.filter {
                    (glyphSearch.isBlank() ||
                        it.name.contains(glyphSearch,ignoreCase=true) ||
                        it.id.contains(glyphSearch,ignoreCase=true) ||
                        it.rarity.contains(glyphSearch,ignoreCase=true)) &&
                        (glyphScope=="全部" ||
                            (glyphScope=="已拥有" && it.owned) ||
                            (rarityLabels[it.rarity]==glyphScope))
                } else glyphItems
                if(glyphTab=="图鉴" || glyphTab=="每日商店") {
                    LazyColumn(modifier=Modifier.fillMaxSize(),
                        contentPadding=PaddingValues(bottom=18.dp)) {
                        items(filtered,key={it.id}) { item ->
                            Row(modifier=Modifier.fillMaxWidth()
                                .padding(horizontal=14.dp,vertical=7.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Box(modifier=Modifier.size(56.dp)
                                    .background(MaterialTheme.colorScheme.secondaryContainer,CircleShape),
                                    contentAlignment=Alignment.Center) {
                                    Text(item.symbol.ifBlank{"✧"},
                                        style=MaterialTheme.typography.headlineMedium)
                                }
                                Spacer(Modifier.padding(horizontal=7.dp))
                                Column(modifier=Modifier.weight(1f)) {
                                    Text(item.name,style=MaterialTheme.typography.titleMedium)
                                    Text((rarityLabels[item.rarity] ?: item.rarity) +
                                        if(item.owned) " · 已拥有" else " · 未解锁",
                                        style=MaterialTheme.typography.labelSmall)
                                    if(item.description.isNotBlank())Text(item.description,
                                        style=MaterialTheme.typography.bodySmall,
                                        maxLines=2)
                                }
                                if(glyphTab=="每日商店") {
                                    OutlinedButton(enabled=!glyphBusy && !item.owned &&
                                        item.price>0 && data.points>=item.price &&
                                        glyphSiteSession,
                                        onClick={glyphBuyTarget=item}) {
                                        Text(if(item.owned) "已拥有" else "${item.price}积分")
                                    }
                                } else if(item.owned) {
                                    TextButton(enabled=!glyphBusy && !item.equipped &&
                                        glyphSiteSession,
                                        onClick={performNativeGlyphAction("equip",item)}) {
                                        Text(if(item.equipped) "已佩戴" else "佩戴")
                                    }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                } else {
                    val extras=if(glyphTab=="节日收藏")data.collections else data.sets
                    LazyColumn(modifier=Modifier.fillMaxSize()) {
                        if(extras.isEmpty())item {
                            Text("该收藏类别暂时没有可显示的条目。",
                                modifier=Modifier.padding(20.dp))
                        }
                        items(extras) { entry ->
                            Card(modifier=Modifier.fillMaxWidth()
                                .padding(horizontal=14.dp,vertical=5.dp)) {
                                Text(entry,modifier=Modifier.padding(14.dp))
                            }
                        }
                        item {
                            Text("节日兑换及主题购买仍需服务端专用授权和原生确认，" +
                                "展示资料并不代表已开启兑换。",
                                modifier=Modifier.padding(15.dp),
                                style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun NativeGlyphBuyDialog() {
        val item=glyphBuyTarget ?: return
        AlertDialog(
            onDismissRequest={if(!glyphBusy)glyphBuyTarget=null},
            title={Text("确认兑换装扮？")},
            text={Text("兑换「${item.name}」将消耗 ${item.price} 字符积分。" +
                "只有服务器返回成功后才更新余额，兑换不涉及现金。")},
            confirmButton={
                Button(enabled=!glyphBusy,onClick={
                    performNativeGlyphAction("buy",item)
                }) { Text(if(glyphBusy)"处理中…" else "确认兑换") }
            },
            dismissButton={
                TextButton(enabled=!glyphBusy,onClick={glyphBuyTarget=null}){Text("取消")}
            }
        )
    }

    private fun switchWorkspace(next: MailWorkspace) {
        invalidateTransferReceive()
        invalidateAttachmentSave()
        showOrdinaryMailSearch=false
        showAdminMailSearch=false
        showInternalMail=false
        confirmAdminFriendsEntry=false
        showAdminVerificationCenter=false
        // Clear overlays before switching security realms; never display admin
        // registration detail on an ordinary-account screen.
        adminSelectedRegistration = null
        adminSelectedDomain = null
        showNativeAccountDetails = false
        showHumanVerificationPrompt=false
        humanVerificationFlow=false
        humanVerificationBaseline=emptySet()
        showNativeClosureInfo=false
        accountOverviewGeneration.incrementAndGet()
        accountOverviewClient.invalidate()
        accountOverview=null
        accountOverviewBusy=false
        // Selecting even the active workspace closes the menu without reloading mail.
        workspaceSwitcherExpanded = false
        adminQuickMenuOpen=false
        if (workspace == next) return
        clearNativeCreateDraft()
        if (next == MailWorkspace.ADMIN) glyphBuyTarget = null
        else {
            adminTriageStore.invalidate()
            adminQuickActionsExpanded=false
            privateMailGeneration.incrementAndGet()
            privateMailClient.invalidate()
            privateMailBusy=false
            resetPrivateDraftIdentity()
            clearPrivateCompose()
            adminPasskeyGeneration.incrementAndGet()
            nativeAdminPasskeys.cancel()
            cancelAdminPasswordCredentialAction()
            adminRegPassword="";adminRegTotp="";adminRegPolicy=null
            adminPasskeyCapability=null
            adminPasskeyEnrollment=null
            adminPasskeyEnrollmentNotice="尚未核实服务器登记状态"
            adminPasskeyProbeAtMs=0L
            adminPasskeyProbeBusy=false
            adminPasskeyBusy=false
            adminPasskeySheetAtMs=0L
            adminPasskeyAvailability="尚未核验通行密钥服务"
            adminPasskeyReauthAction=""
            // Leaving admin is a presentation change, not server logout.
            // Clear all in-memory privileged rows; a return requires checking
            // the still-valid independent admin session via /api/admin/status.
            adminGeneration.incrementAndGet()
            nativeAdminClient.invalidatePendingResponses()
            adminAuthenticated=false
            adminBusy=false
            adminLoadedAt.clear()
            adminMailboxes=emptyList()
            adminMessages=emptyList()
            adminSelectedMailbox=null
            adminSelectedMessage=null
            adminSelectedMessageId=null
            adminManagedDomains=emptyList()
            adminInventoryDomains=emptyList()
            adminRecordedAddresses=emptyList()
            adminActivationGeneration.incrementAndGet()
            adminActivationTarget=null
            adminActivationError=""
            adminActivationNotice=""
        adminMutationNotice=""
            adminRegisteredAccounts=emptyList()
            adminExternalEmails=emptyList()
            adminSelectedExternalEmail=null
            adminSelectedExternalDetail=null
            adminExternalDetailGeneration.incrementAndGet()
            adminExternalDetailBusy=false
            adminSecurityState=null
            adminGlyphGeneration.incrementAndGet()
            adminGlyphSnapshot=null
            adminGlyphBuyTarget=null
            adminGlyphBusy=false
            adminDeleteTarget = null
            adminRevokeTrustedTarget = null
            showAdminCreateDialog = false
        }
        workspace = next
        adminRestoreGeneration.incrementAndGet()
        adminRestoreChecking=false
        if(next==MailWorkspace.ORDINARY)
            workspacePrefs.edit().putString("last_workspace","ordinary").apply()
        else if(adminAuthenticated)
            workspacePrefs.edit().putString("last_workspace","admin").apply()
        if (next == MailWorkspace.ADMIN) {
            openSection(MailSection.ADMIN)
        } else {
            openSection(MailSection.INBOX)
        }
    }

    private fun selectAdminNavigation(tab: AdminDestinationTab) {
        if (workspace != MailWorkspace.ADMIN) return
        if (tab == AdminDestinationTab.PRIVATE) {
            openSection(MailSection.PRIVATE)
        } else {
            val target = tab.pane ?: return
            if (activeSection != MailSection.ADMIN) {
                adminPane = target
                openSection(MailSection.ADMIN)
            } else if (adminAuthenticated) {
                openAdminNativePane(target)
            } else {
                adminPane = target
            }
        }
    }

    private fun openSection(section: MailSection) {
        if(workspace==MailWorkspace.ADMIN && activeSection==MailSection.ADMIN && section!=MailSection.ADMIN &&
            (adminPasskeyBusy||adminSystemCredentialBusy))return
        invalidateTransferReceive()
        invalidateAttachmentSave()
        showOrdinaryMailSearch=false
        showAdminMailSearch=false
        showInternalMail=false
        confirmAdminFriendsEntry=false
        showAdminVerificationCenter=false
        showTools = false
        if (section == MailSection.SETTINGS) {
            if (activeSection != MailSection.SETTINGS) previousWebSection = activeSection
            browser?.onPause()
            activeSection = MailSection.SETTINGS
            return
        }
        val old = browser
        val previousKey = BrowserSessionRouting.key(activeSection)
        val nextKey = BrowserSessionRouting.key(section)
        when (section) {
            MailSection.INBOX, MailSection.MAILBOXES -> {
                showNativeMail = true
                webLoginInProgress = false
                nativeSearchQuery = ""
                nativeCodesOnly = false
            }
            MailSection.ADMIN, MailSection.TRANSFER, MailSection.PRIVATE,
            MailSection.DECOR -> showNativeToolsPanel = true
            MailSection.SETTINGS -> Unit
        }
        activeSection = section
        previousWebSection = section
        if (previousKey != nextKey || section == MailSection.MAILBOXES) {
            ordinaryReadGeneration.incrementAndGet()
            pendingNativeMessageId = null
            nativeMailDetail = null
            nativeReadCommandUnavailable = false
        }
        if (previousKey != nextKey) old?.onPause()
        // Native tabs never loadUrl; any website state remains in its private scope.
        sectionBrowsers[nextKey]?.onResume()
        if (section == MailSection.INBOX || section == MailSection.MAILBOXES) {
            if (nativeDeviceClient.isBound()) refreshNativeApiIfNeeded()
            else requestMissingNativeSnapshot()
        } else if (section == MailSection.ADMIN && showNativeToolsPanel) {
            refreshNativeAdmin()
        } else if (section == MailSection.PRIVATE) {
            privateMailReady = privateMailClient.hasLocalSession()
        } else if (section == MailSection.DECOR) {
            refreshNativeGlyphs()
        }
    }

    /** Advanced administrator functions always open OUTSIDE the native APK.
     * The in-app ADMIN tab is exclusively a Compose screen, never a WebView.
     */
    /** User-initiated settings only: never change the selected provider ourselves. */
    private fun openAdminCredentialProviderSettings() {
        if(!unlocked||workspace!=MailWorkspace.ADMIN||adminBusy||adminPasskeyBusy||adminSystemCredentialBusy)return
        if(Build.VERSION.SDK_INT>=34){
            try {
                startActivity(Intent("android.settings.CREDENTIAL_PROVIDER").setData(Uri.parse("package:"+packageName)))
                return
            }catch(_:ActivityNotFoundException){}catch(_:SecurityException){}
        }
        try{startActivity(Intent(Settings.ACTION_SETTINGS))}
        catch(_:ActivityNotFoundException){adminPasskeyNotice="无法打开系统设置，请手动搜索通行密钥或自动填充。"}
        catch(_:SecurityException){adminPasskeyNotice="系统限制打开设置，请手动搜索通行密钥或自动填充。"}
    }

    private fun openAdvancedAdminWebsite(url: String) {
        if (!unlocked || !AdminUrlPolicy.isTrustedMainFrame(url) ||
            NativeSectionRouting.explicitWebsiteTarget(url) != MailSection.ADMIN) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            message = "无法打开系统浏览器；管理员原生界面保持不变。"
        }
    }

    /** Only a deliberate website action opens first-party HTML. */
    private fun navigateTo(url: String) {
        if (!unlocked) return
        val target = NativeSectionRouting.explicitWebsiteTarget(url) ?: return
        if (target == MailSection.ADMIN) {
            openAdvancedAdminWebsite(url)
            return
        }
        adminGeneration.incrementAndGet()
        nativeAdminClient.invalidatePendingResponses()
        adminBusy = false
        val oldKey = BrowserSessionRouting.key(activeSection)
        val nextKey = BrowserSessionRouting.key(target)
        if (oldKey != nextKey) browser?.onPause()
        activeSection = target
        previousWebSection = target
        showTools = false
        ordinaryReadGeneration.incrementAndGet()
        pendingNativeMessageId = null
        nativeMailDetail = null
        nativeReadCommandUnavailable = false
        if (target == MailSection.INBOX) {
            invalidateAttachmentSave();showNativeMail = false
            webLoginInProgress = true
        } else {
            showNativeToolsPanel = false
            webLoginInProgress = false
        }
        val existing = sectionBrowsers[nextKey]
        if (existing == null) {
            when (target) {
                MailSection.INBOX -> pendingPublicUrl = url
                MailSection.TRANSFER -> pendingTransferUrl = url
                else -> Unit
            }
        } else {
            existing.onResume()
            if (existing.url != url) existing.loadUrl(url)
        }
    }

    /** Recover a lost Compose snapshot without reloading the website or launching login. */
    private fun requestMissingNativeSnapshot() {
        if (!unlocked || nativeInbox != null || !isCurrentPublicMailDocument()) return
        val stamp = SystemClock.elapsedRealtime()
        if (lastNativeSnapshotRequestAtMs != 0L &&
            stamp - lastNativeSnapshotRequestAtMs < 15_000L) return
        if (sendNativeMailboxCommand("refresh")) lastNativeSnapshotRequestAtMs = stamp
    }

    /** Format server Unix-millisecond timestamps using the device's local time. */
    private fun formatNativeMessageTime(value: Long): String {
        if (value < 946684800000L || value > 4102444800000L) return ""
        return java.text.DateFormat.getDateTimeInstance(
            java.text.DateFormat.SHORT, java.text.DateFormat.SHORT
        ).format(java.util.Date(value))
    }

    /** First-party native HTTPS login; no WebView, site session Cookie or admin scope. */
    private fun submitNativeLogin() {
        if (!unlocked || nativeLoginBusy || nativeDeviceClient.isBound()) return
        val email = nativeLoginEmail.trim()
        val password = nativeLoginPassword
        val totp = nativeLoginTotp.trim()
        if (email.isBlank() || password.length !in 8..128) {
            nativeLoginError = "请输入有效邮箱及密码（至少 8 位）。"
            return
        }
        val generation = nativeRequestGeneration.incrementAndGet()
        val loginGrantEpoch = nativeDeviceClient.snapshotLoginEpoch()
        val loginLabel = nativePairLabel
        nativeLoginBusy = true
        nativeLoginError = ""
        nativeIo.execute {
            val result = nativeDeviceClient.login(email, password, totp, loginLabel, loginGrantEpoch)
            runOnUiThread {
                if (nativeRequestGeneration.get() != generation) return@runOnUiThread
                nativeLoginBusy = false
                if (!unlocked) return@runOnUiThread
                if (result.status == 201 && nativeDeviceClient.isBound()) {
                    nativeLoginPassword = ""
                    nativeLoginTotp = ""
                    nativeLoginError = ""
                    nativeInbox = null
                    nativeOfflineCache.clear()
                    nativeLastSuccessfulSyncMs=0L
                    nativeApiActive = false
                    message = "账号已安全绑定到本机，正在同步邮件。"
                    refreshNativeApi()
                } else {
                    nativeLoginError = NativeLoginFeedback.describe(result.status, result.error)
                }
            }
        }
    }

    /** Signed native API with a read-only encrypted offline metadata fallback. */
    private fun refreshNativeApi() {
        if (!unlocked || !nativeDeviceClient.isBound() || nativeApiLoading) return
        val deviceId = nativeDeviceClient.currentId() ?: return
        val generation = nativeRequestGeneration.incrementAndGet()
        val cacheEpoch = nativeOfflineCache.epoch()
        val validator = nativeListValidator?.takeIf {
            nativeApiActive && nativeInbox?.nativeReadSupported == true &&
                it.device == deviceId && it.mailbox == nativeInbox?.currentId &&
                it.rows === nativeInbox?.messages
        }
        nativeListValidator = null
        nativeApiLoading = true
        nativeIo.execute {
            val cached = nativeOfflineCache.restore(deviceId)
            if(cached != null) runOnUiThread {
                if(unlocked && nativeDeviceClient.currentId()==deviceId &&
                    nativeRequestGeneration.get()==generation && nativeInbox==null) {
                    nativeInbox=cached
                    nativeApiActive=false
                    nativeApiNotice="离线历史列表；联网验证后才可阅读正文。"
                    showNativeMail=true
                }
            }
            val mailboxes = nativeDeviceClient.fetch("/api/account/native-device/mailboxes")
            val parsedMailboxes = NativeInboxRows.mailboxes(mailboxes.value?.optJSONArray("mailboxes"))
            if (mailboxes.status != 200 || parsedMailboxes == null) {
                runOnUiThread {
                    if (nativeRequestGeneration.get() != generation) return@runOnUiThread
                    nativeApiLoading = false
                    if (unlocked && nativeDeviceClient.currentId() == deviceId) {
                        nativeApiNotice = when (mailboxes.status) {
                            401 -> "设备授权未通过验证；本机凭据保留，请检查时间及网络后重试。"
                            503 -> "服务器原生接口尚未启用，现有数据未被更改。"
                            else -> if(mailboxes.status==200)
                                "服务器邮箱列表格式无效；已隐藏未验证的邮件。" else
                                "原生邮箱同步失败：HTTP ${mailboxes.status}"
                        }
                        nativeApiActive = false
                        ordinaryReadGeneration.incrementAndGet()
                        ordinaryDetailCache.clear()
                        pendingNativeMessageId = null
                        nativeMailDetail = null
                        // A revoked grant must not expose cached metadata. Transient
                        // outages preserve history but never authorize message reads.
                        val transient = mailboxes.status == 503 || mailboxes.status == 0
                        nativeInbox = if(transient)
                            (nativeInbox ?: cached)?.copy(
                                statusText="离线历史列表 · 未验证最新授权",
                                nativeReadSupported=false) else null
                        if (mailboxes.status == 401) {
                            rejectNativeReadAuthorization()
                        }
                    }
                }
                return@execute
            }
            val rows = parsedMailboxes
            val prefs = getSharedPreferences("orbit_native_device_v1", Context.MODE_PRIVATE)
            val selected = rows.firstOrNull { it.id == prefs.getString("selected_mailbox_id", "") }
                ?: rows.firstOrNull()
            val locked = selected?.isProtected == true
            val requestedValidator = validator?.takeIf { it.mailbox == selected?.id }
            val requestedToken = requestedValidator?.token ?: "full"
            val messageResult = if (selected != null && !locked)
                nativeDeviceClient.fetch("/api/account/native-device/mailboxes/${selected.id}/messages", requestedToken)
                else null
            if (messageResult?.status == 401) {
                runOnUiThread {
                    if (nativeRequestGeneration.get() == generation && unlocked &&
                        nativeDeviceClient.currentId() == deviceId) rejectNativeReadAuthorization()
                }
                return@execute
            }
            val mail = mutableListOf<NativeMailRow>()
            val payload = messageResult?.value
            val messages = payload?.optJSONArray("messages")
            val responseToken = payload?.optString("snapshot")?.takeIf {
                it.matches(Regex("^[a-f0-9]{64}$"))
            }
            val responseKind = NativeInboxResponsePolicy.classify(
                messageResult?.status ?: 0, selected?.id, payload?.opt("mailbox_id") as? String,
                payload?.opt("unchanged"), payload?.has("messages") == true, messages != null,
                requestedValidator?.token, responseToken)
            val unchanged = responseKind == NativeInboxResponsePolicy.Kind.UNCHANGED
            val parsedMessages = if(responseKind == NativeInboxResponsePolicy.Kind.FULL)
                NativeInboxRows.messages(messages,::formatNativeMessageTime) else null
            val messageListVerified = (unchanged && requestedValidator != null) || parsedMessages != null
            if (unchanged && requestedValidator != null) mail.addAll(requestedValidator.rows)
            else if(parsedMessages != null) mail.addAll(parsedMessages)
            val snapshot = NativeInboxSnapshot(
                currentId = selected?.id.orEmpty(),
                currentAddress = selected?.address.orEmpty(),
                locked = locked,
                selectedDomain = "",
                availableDomains = emptyList(),
                canCreate = false,
                nativeReadSupported = messageListVerified && !locked,
                busy = false,
                statusText = if(selected!=null && !locked && !messageListVerified)
                    "邮件列表未同步成功，不能判定暂无邮件"
                    else "使用 Android 设备授权 API（账号自有邮箱）",
                mailboxes = rows,
                messages = mail,
            )
            // Only successful, unprotected metadata is persisted. UI state remains
            // guarded by a generation and the non-exportable Keystore binding.
            if(selected != null && !locked && messageListVerified &&
                nativeRequestGeneration.get()==generation &&
                nativeDeviceClient.currentId()==deviceId) {
                nativeOfflineCache.store(deviceId,snapshot,cacheEpoch)
            }
            runOnUiThread {
                if (nativeRequestGeneration.get() != generation) return@runOnUiThread
                nativeApiLoading = false
                if (!unlocked || nativeDeviceClient.currentId() != deviceId) return@runOnUiThread
                // Successful signed mailbox enumeration establishes the device
                // grant independently of the selected mailbox's message fetch.
                // A transient message error must not block switching mailboxes.
                nativeApiActive = true
                nativeLastSuccessfulSyncMs=if(messageListVerified || selected==null || locked)
                    SystemClock.elapsedRealtime() else 0L
                nativeApiNotice = if (selected != null && !locked && !messageListVerified) {
                    "已核验邮箱 "+selected.address+"，但邮件列表读取失败（HTTP "+
                    (messageResult?.status ?: 0)+
                    if(messageResult?.status==200) "，响应缺少 messages 或快照校验失败）。" else "）。"+
                    "不能判定为空邮箱，请稍后刷新。"
                } else if(selected==null)
                    "此普通账号尚未返回可访问的邮箱。管理员收件箱需在独立管理员入口查看。"
                else ""
                val detailMissing = nativeMailDetail?.let { detail ->
                    detail.mailboxId == snapshot.currentId && mail.none { it.id == detail.id }
                } == true
                val pendingMissing = pendingNativeMessageId?.let { id -> mail.none { it.id == id } } == true
                if (nativeInbox?.currentId != snapshot.currentId || locked || !messageListVerified ||
                    detailMissing || pendingMissing) {
                    ordinaryReadGeneration.incrementAndGet()
                    ordinaryDetailCache.clear()
                    pendingNativeMessageId = null
                    nativeMailDetail = null
                }
                val prior = nativeInbox
                if (messageListVerified && NewMailArrivalPolicy.hasArrival(prior,snapshot)) {
                    val stamp=SystemClock.elapsedRealtime()
                    if (MailNoticePolicy.canDeliver(stamp,lastNewMailNoticeAtMs) &&
                        showMailNotification()) lastNewMailNoticeAtMs=stamp
                }
                nativeInbox = if(selected!=null && !locked && !messageListVerified &&
                    prior!=null && prior.currentId==selected.id)
                    prior.copy(
                        mailboxes=NativeIncrementalMerge.mailboxes(prior.mailboxes,rows),
                        nativeReadSupported=false,
                        statusText="邮件列表读取失败；保留本机历史元数据，未核实最新邮件")
                else NativeIncrementalMerge.snapshot(prior,snapshot)
                val rendered = nativeInbox?.messages
                nativeListValidator = if (messageListVerified && !locked && selected != null &&
                    responseToken != null && rendered != null && rendered == mail)
                    NativeListValidator(deviceId, selected.id, responseToken, rendered) else null
                showNativeMail = true
            }
        }
    }

    // A 401 is not proof of revocation: the Worker also uses it for clock,
    // signature and nonce failures. Deny all reads but keep the non-exportable key.
    private fun rejectNativeReadAuthorization() {
        showOrdinaryMailSearch=false
        nativeMutationGeneration.incrementAndGet();nativeMutationBusy=false;nativeMutationNotice="";nativeMutationDevice=null
        invalidateTransferReceive()
        invalidateAttachmentSave()
        clearNativeCreateDraft()
        nativeListValidator = null
        nativeRequestGeneration.incrementAndGet()
        ordinaryReadGeneration.incrementAndGet()
        nativeOfflineCache.cancelPendingWrites()
        nativeOfflineCache.clear()
        ordinaryDetailCache.clear()
        nativeLastSuccessfulSyncMs = 0L
        nativeApiActive = false
        nativeApiLoading = false
        nativeInbox = null
        nativeMailDetail = null
        pendingNativeMessageId = null
        nativeLoginPassword = ""
        nativeLoginTotp = ""
        nativeApiNotice = "设备授权未通过验证；已隐藏邮件并清除离线缓存。本机密钥保留。请检查系统时间后重试；确认授权撤销时可在设置中清除凭据并重新绑定。"
    }

    private fun readMessageViaNativeApi(id: String) {
        val mailbox = nativeInbox?.currentId ?: return
        if (!unlocked || !nativeApiActive || nativeInbox?.nativeReadSupported != true ||
            !NativeInboxPolicy.isSafeId(mailbox) || !NativeInboxPolicy.isSafeId(id) ||
            nativeInbox?.messages?.any { it.id == id } != true) return
        pendingNativeMessageId = id
        nativeMailDetail = null
        nativeReadCommandUnavailable = false
        val deviceId = nativeDeviceClient.currentId() ?: return
        val readGeneration = ordinaryReadGeneration.incrementAndGet()
        nativeReadIo.execute {
            val result = nativeDeviceClient.fetch("/api/account/native-device/mailboxes/$mailbox/messages/$id")
            runOnUiThread {
                if (!unlocked || !nativeApiActive || ordinaryReadGeneration.get() != readGeneration ||
                    nativeDeviceClient.currentId() != deviceId || pendingNativeMessageId != id ||
                    nativeInbox?.currentId != mailbox) return@runOnUiThread
                if (result.status == 401) {
                    rejectNativeReadAuthorization()
                    return@runOnUiThread
                }
                val item = result.value
                if (result.status != 200 || item == null ||
                    item.optString("id") != id || item.optString("mailbox_id") != mailbox) {
                    pendingNativeMessageId = null
                    ordinaryDetailCache.remove(ordinaryDetailKey(mailbox,id))
                    nativeReadCommandUnavailable = true
                    nativeApiNotice = "该邮件暂不可通过原生接口读取（HTTP ${result.status}）。"
                    if (result.status == 423 || result.status == 404) {
                        nativeListValidator = null
                        nativeInbox = nativeInbox?.copy(nativeReadSupported=false)
                        refreshNativeApi()
                    }
                    return@runOnUiThread
                }
                nativeMailDetail = NativeMailDetail(mailbox, id,
                    item.optString("sender").take(160),
                    item.optString("recipient").take(254),
                    item.optString("subject").take(240),
                    formatNativeMessageTime(item.optLong("received_at", 0L)),
                    item.optString("text_body").take(8000),
                    item.optString("html_body").take(16000),
                    item.optString("possible_code").takeIf {
                        Regex("^[A-Za-z0-9-]{4,16}$").matches(it)
                    }.orEmpty(),
                    NativeMailLinks.read(item.optJSONArray("safe_links"),
                        item.optString("text_body"),item.optString("html_body")))
                nativeMailDetail?.let { detail ->
                    ordinaryDetailCache[ordinaryDetailKey(mailbox,id)] =
                        SystemClock.elapsedRealtime() to detail
                    if(ordinaryDetailCache.size>12)
                        ordinaryDetailCache.remove(ordinaryDetailCache.keys.first())
                }
                showNativeMail = true
            }
        }
    }

    /** Revocation is performed by signed request; failures never falsely claim success. */
    private fun revokeNativeDeviceOnServer() {
        if (!unlocked || !nativeDeviceClient.isBound() || nativeApiLoading) return
        val transferOwner=nativeDeviceClient.currentId()?:return
        invalidateTransferReceive()
        clearNativeCreateDraft()
        nativeRequestGeneration.incrementAndGet()
        ordinaryReadGeneration.incrementAndGet()
        ordinaryDetailCache.clear()
        nativeOfflineCache.cancelPendingWrites()
        nativeApiLoading = true
        nativeApiActive = false
        nativeInbox = null
        nativeMailDetail = null
        pendingNativeMessageId = null
        nativeIo.execute {
            val response = nativeDeviceClient.revokeSelf()
            val revoked = response.status == 200 && response.value?.optBoolean("revoked") == true
            if (revoked) {
                nativeOfflineCache.clear()
                nativeLastSuccessfulSyncMs=0L
                try { nativeDeviceClient.clearLocalBinding() } catch (_: Exception) {
                    // Server revocation already succeeded. The stale device ID cannot authenticate.
                }
                purgeRevokedTransferCheckpoint(transferOwner)
            }
            runOnUiThread {
                nativeApiLoading = false
                if (revoked) {
                    setPushOptIn(false)
                    setPushRevokePending(false)
                }
                if (!unlocked) return@runOnUiThread
                message = if (revoked) "服务器已撤销此 Android 设备授权，本机退出原生邮箱。"
                    else "服务器撤销失败（HTTP ${response.status}）。本机密钥保留，可重试；请勿误认为已解绑。"
                nativeApiNotice = message
            }
        }
    }

    /** Explicit user action only: website performs session-bound password/TOTP verification. */
    private fun submitNativePair() {
        val web = publicWebView()
        if (!unlocked || web == null || !isCurrentPublicMailDocument() ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.POST_WEB_MESSAGE)) {
            message = "请先在普通账号登录网站完成身份验证，再返回绑定设备。"
            return
        }
        try {
            val packet = nativeDeviceClient.createPairPayload(
                nativePairLabel.trim(), nativePairPassword, nativePairTotp)
            pendingPairNonce = packet.getString("nonce")
            WebViewCompat.postWebMessage(web, WebMessageCompat(packet.toString()),
                Uri.parse("https://inbox.kango99w.de"))
            showNativePairDialog = false
            message = "设备绑定请求已发送，等待服务器验证。"
        } catch (_: Exception) {
            message = "设备密钥创建或绑定请求失败。"
        } finally {
            nativePairPassword = ""
            nativePairTotp = ""
        }
    }

    /** Only a tap on the native UI can send a bounded action to the current site. */
    private fun sendNativeMailboxCommand(action: String, value: String? = null): Boolean {
        val web = publicWebView() ?: return false
        if (!unlocked || !isCurrentPublicMailDocument() ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.POST_WEB_MESSAGE)) return false
        if (action !in setOf("create_random","create_custom","select_mailbox",
                "select_domain","refresh","show_create","read_message")) return false
        val packet = org.json.JSONObject().put("v",1).put("action",action)
        when (action) {
            "create_custom" -> {
                if (value == null || !Regex("^[a-z0-9](?:[a-z0-9-]{0,29}[a-z0-9])?$")
                        .matches(value)) return false
                packet.put("local",value)
            }
            "select_mailbox" -> {
                if (value == null || !NativeInboxPolicy.isSafeId(value) ||
                    nativeInbox?.mailboxes?.none { it.id == value } != false) return false
                packet.put("id",value)
            }
            "read_message" -> {
                if (value == null || !NativeInboxPolicy.isSafeId(value) ||
                    nativeInbox?.locked == true ||
                    nativeInbox?.messages?.none { it.id == value } != false) return false
                packet.put("id",value)
            }
            "select_domain" -> {
                if (value == null || value !in nativeInbox?.availableDomains.orEmpty()) return false
                packet.put("domain",value)
            }
        }
        WebViewCompat.postWebMessage(
            web, WebMessageCompat(packet.toString()), Uri.parse("https://inbox.kango99w.de")
        )
        return true
    }

    private fun setPushOptIn(value: Boolean) {
        // Cancel deferred registrations before persisting opt-out. Never claim that
        // local cancellation alone proves server token revocation.
        if (!value) OrbitPushRetry.cancel(applicationContext)
        val stored = getSharedPreferences("orbit_push",MODE_PRIVATE)
            .edit().putBoolean("opt_in",value).commit()
        backgroundPushOptIn = value && stored
        if (value && !stored) backgroundPushStatus = "通知授权无法持久保存；未登记设备。"
    }

    private fun setPushRevokePending(value: Boolean) {
        backgroundPushRevokePending = value
        getSharedPreferences("orbit_push",MODE_PRIVATE).edit()
            .putBoolean("revoke_pending",value).apply()
    }

    private fun pushInstallationId(): String {
        val prefs = getSharedPreferences("orbit_push",MODE_PRIVATE)
        val current = prefs.getString("installation_id",null)
        if (current != null && Regex("^[A-Za-z0-9_-]{16,72}$").matches(current)) return current
        val generated = java.util.UUID.randomUUID().toString().replace("-","")
        prefs.edit().putString("installation_id",generated).apply()
        return generated
    }

    private fun sendPushAction(action: String, token: String? = null): Boolean {
        val web = publicWebView() ?: return false
        if (!unlocked || !isCurrentPublicMailDocument() ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.POST_WEB_MESSAGE)) return false
        if (action !in setOf("push_register","push_revoke")) return false
        val packet = org.json.JSONObject().put("v",1).put("action",action)
            .put("installation_id",pushInstallationId())
        if (action == "push_register") {
            if (token == null || token.length !in 40..4096 ||
                !Regex("^[A-Za-z0-9:_~.\\-]{40,4096}$").matches(token)) return false
            packet.put("token",token)
        }
        WebViewCompat.postWebMessage(
            web,WebMessageCompat(packet.toString()),Uri.parse("https://inbox.kango99w.de")
        )
        return true
    }

    private fun tryRegisterPush() {
        if (!BackgroundPushConsent.mayDeliver(backgroundPushOptIn,backgroundPushRevokePending) ||
            !unlocked || !OrbitPushConfig.ensureInitialized(this))
            return
        // Never open a hidden WebView to acquire a site cookie for native mail push.
        if (!nativeDeviceClient.isBound()) {
            backgroundPushStatus = "请先完成普通账号原生登录，才能登记邮件提醒。"
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val stamp = SystemClock.elapsedRealtime()
        if (lastPushAttemptAtMs != 0L && stamp-lastPushAttemptAtMs < 15*60*1000L) return
        lastPushAttemptAtMs = stamp
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                if (!BackgroundPushConsent.mayDeliver(
                    backgroundPushOptIn,backgroundPushRevokePending) || !unlocked)
                    return@addOnSuccessListener
                val installation = pushInstallationId()
                nativeIo.execute {
                    if (!BackgroundPushConsent.mayDeliver(
                        backgroundPushOptIn,backgroundPushRevokePending)) return@execute
                    val response = nativeDeviceClient.registerPush(installation,token)
                    runOnUiThread {
                        if (!BackgroundPushConsent.mayDeliver(
                            backgroundPushOptIn,backgroundPushRevokePending)) return@runOnUiThread
                        backgroundPushStatus =
                            if (response.status == 201 && response.value?.optBoolean("registered") == true)
                                "服务器已确认原生设备登记；等待真实邮件验证投递。"
                            else "后台推送尚未接通：HTTP " + response.status + "；未确认设备登记。"
                    }
                }
            }
            .addOnFailureListener {
                backgroundPushStatus = "设备令牌暂不可用；检查 Google Play 服务与网络。"
            }
    }

    private fun requestBackgroundPush() {
        if (!nativeDeviceClient.isBound()) {
            backgroundPushStatus = "先完成普通邮箱原生登录，网页会话不会代替设备授权。"
            return
        }
        if (!BackgroundPushConsent.mayEnable(backgroundPushRevokePending)) {
            backgroundPushStatus = "服务端撤销尚未确认。请在普通邮箱完成撤销，避免旧令牌继续收信。"
            return
        }
        if (!OrbitPushConfig.configured) {
            backgroundPushStatus = "Firebase 项目未配置，暂不能启用后台通知。"
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pushPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            setPushOptIn(true)
            tryRegisterPush()
        }
    }

    private fun revokeBackgroundPush() {
        // Fail closed locally before any best-effort website/server request.
        // FCM notification payloads may still be displayed by the OS until the server
        // revokes the device; a local opt-out alone is not remote revocation.
        setPushOptIn(false)
        setPushRevokePending(true)
        lastPushAttemptAtMs = 0L
        retryServerPushRevocation()
    }

    private fun retryServerPushRevocation() {
        if (!backgroundPushRevokePending) return
        if (!nativeDeviceClient.isBound()) {
            backgroundPushStatus = "本机已停用提醒；设备授权已失效，请从账号安全设置撤销旧设备。"
            return
        }
        backgroundPushStatus = "本机提醒已停用，正在通过设备签名撤销服务器登记。"
        val installation = pushInstallationId()
        nativeIo.execute {
            val response = nativeDeviceClient.revokePush(installation)
            runOnUiThread {
                if (!backgroundPushRevokePending) return@runOnUiThread
                if (response.status == 200 && response.value?.optBoolean("revoked") == true) {
                    setPushRevokePending(false)
                    backgroundPushStatus = "服务器已确认撤销；不会自动重新登记。"
                } else {
                    backgroundPushStatus = "本机提醒已停用，但服务器撤销未确认；可重试或进入账号安全设置。"
                }
            }
        }
    }

    private fun copyMailboxAddress(address: String) {
        if (!unlocked || address.isBlank() || address.length > 254) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("邮箱地址",address))
        message = "邮箱地址已复制。"
    }

    /** Visible only for real human interaction, never a solved CAPTCHA surrogate. */
    private fun requestHumanVerification(reason:String="TURNSTILE_REQUIRED") {
        if(!unlocked || workspace!=MailWorkspace.ORDINARY || humanVerificationFlow) return
        val stamp=SystemClock.elapsedRealtime()
        if(lastHumanVerificationPromptAtMs!=0L &&
            stamp-lastHumanVerificationPromptAtMs in 0..900L) return
        lastHumanVerificationPromptAtMs=stamp
        humanVerificationCode=reason
        showHumanVerificationPrompt=true
    }

    private fun openHumanVerificationWebsite() {
        if(!unlocked || workspace!=MailWorkspace.ORDINARY) return
        showHumanVerificationPrompt=false
        showCreateMailbox=false
        if(humanVerificationFlow)return
        humanVerificationFlow=true
        humanVerificationBaseline=nativeInbox?.mailboxes?.map { it.id }?.toSet().orEmpty()
        // A regular first-party WebView owns the real Turnstile iframe and
        // its single-use token. The browser will send the ordinary create POST.
        navigateTo("https://inbox.kango99w.de/?orbit_app=android#orbit-create")
    }

    @Composable
    private fun HumanVerificationDialog() {
        AlertDialog(
            onDismissRequest={showHumanVerificationPrompt=false},
            title={Text("需要人工安全验证")},
            text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(when(humanVerificationCode) {
                    "TURNSTILE_EXPIRED" -> "上次验证已过期，请重新手动完成。"
                    "TURNSTILE_FAILED" -> "安全验证未通过，可重新尝试。"
                    else -> "服务器要求完成人机验证后才能创建邮箱。"
                },style=MaterialTheme.typography.bodyMedium)
                Text("仅在本应用的第一方网页区域显示 Cloudflare 验证。请自行完成挑战，系统不会自动识别、跳过或重复提交。",
                    style=MaterialTheme.typography.bodySmall)
                Text("已加载的原生邮箱页面保持状态；完成创建后会返回原生界面。网站验证失效、断网或限流时不能保证创建成功。",
                    style=MaterialTheme.typography.bodySmall)
            }},
            confirmButton={TextButton(onClick=::openHumanVerificationWebsite) {
                Text("在应用内验证")
            }},
            dismissButton={TextButton(onClick={showHumanVerificationPrompt=false}) {
                Text("稍后")
            }}
        )
    }

    @Composable
    private fun NativeCreateMailboxDialog(snapshot: NativeInboxSnapshot) {
        val useWebsiteCreation = nativeApiActive || nativeDeviceClient.isBound()
        val domains = snapshot.availableDomains
        val chosen = nativeCreateDomain.takeIf { it in domains } ?: snapshot.selectedDomain
        val validPrefix = Regex("^[a-z0-9](?:[a-z0-9-]{0,29}[a-z0-9])?$")
            .matches(nativeCreateLocal.trim().lowercase())
        var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCreateMailbox = false },
            title = { Text("创建邮箱") },
            text = {
                Column(modifier=Modifier.heightIn(max=430.dp)
                    .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NativeMailboxQuotaSummary(accountOverview,accountOverviewBusy)
                    TextButton(onClick=::refreshAccountOverview,enabled=!accountOverviewBusy) {
                        Text("重新校验额度")
                    }
                    Text("邮箱归属、最终容量和安全验证仍由网站服务器检查。",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick={requestHumanVerification()},modifier=Modifier.fillMaxWidth()) {
                        Text("安全验证 / Turnstile")
                    }
                    if (useWebsiteCreation) {
                        Text("将在网站创建页选择域名和自定义前缀，并完成服务端安全检查。",
                            style = MaterialTheme.typography.bodyMedium)
                    } else {
                    OutlinedButton(
                        onClick = { expanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("邮箱域名：@${chosen.ifEmpty { "请选择" }}") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        domains.forEach { option ->
                            DropdownMenuItem(text = { Text("@$option") }, onClick = {
                                expanded = false
                                nativeCreateDomain = option
                                if(!nativeApiActive && !nativeDeviceClient.isBound() &&
                                    !sendNativeMailboxCommand("select_domain",option)) {
                                    message = "网页尚未准备好，请使用完整网页创建。"
                                }
                            })
                        }
                    }
                    OutlinedTextField(
                        value = nativeCreateLocal,
                        onValueChange = { nativeCreateLocal = it.take(32) },
                        label = { Text("自定义前缀（留空随机创建）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    }
                    if (snapshot.statusText.isNotBlank()) {
                        Text(snapshot.statusText,style = MaterialTheme.typography.bodySmall)
                    }
                    if (!snapshot.canCreate) {
                        Text("请到网页完成验证码、容量检查或受保护邮箱设置。",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = (nativeApiActive || nativeDeviceClient.isBound()) ||
                        (snapshot.canCreate && !snapshot.busy &&
                        chosen.isNotEmpty() && chosen == snapshot.selectedDomain &&
                        (nativeCreateLocal.isBlank() || validPrefix)),
                    onClick = {
                        if(nativeApiActive || nativeDeviceClient.isBound()) {
                            showCreateMailbox=false
                            nativeCreateLocal = ""
                            navigateTo("https://inbox.kango99w.de/?orbit_app=android#orbit-create")
                            message="已打开服务端创建流程；这里展示的容量快照不代表创建成功。"
                            return@TextButton
                        }
                        val prefix = nativeCreateLocal.trim().lowercase()
                        val success = sendNativeMailboxCommand(
                            if (prefix.isEmpty()) "create_random" else "create_custom",
                            prefix.takeIf { it.isNotEmpty() }
                        )
                        if (success) {
                            showCreateMailbox = false
                            nativeCreateLocal = ""
                            message = "请求已提交；只有邮箱列表更新才代表创建成功。"
                        } else message = "当前网页未准备好，请使用完整网页。"
                    }
                ) { Text(if(nativeApiActive || nativeDeviceClient.isBound())
                    "继续安全创建" else "创建") }
            },
            dismissButton = {
                TextButton(onClick = { clearNativeCreateDraft() }) { Text("取消") }
            }
        )
    }

    /** Creating account-owned mailboxes still requires the existing server's CSRF/Turnstile checks. */
    // Preserve draft through incidental dialog dismissal within the same
    // unlocked workspace, never through lock/logout/realm or grant changes.
    private fun clearNativeCreateDraft() {
        showCreateMailbox = false
        nativeCreateLocal = ""
        nativeCreateDomain = ""
    }

    private fun requestMailboxCreation(snapshot: NativeInboxSnapshot) {
        if(nativeCreateDomain !in snapshot.availableDomains) nativeCreateDomain = snapshot.selectedDomain
        showCreateMailbox = true
        refreshAccountOverview()
    }

    /** Stay in Compose, even when the server-side native reader is not yet deployed. */
    private fun openNativeMessage(id: String) {
        invalidateAttachmentSave()
        if(nativeDeviceClient.isBound() && !nativeApiActive) {
            message="离线只支持历史标题；请联网重新校验后阅读正文。"
            return
        }
        // Historical titles from a failed list refresh cannot authorize cached detail.
        if (nativeApiActive && nativeInbox?.nativeReadSupported != true) {
            message="邮件列表尚未核验，请先刷新后阅读正文。"
            return
        }
        // A fast second tap must not enqueue a duplicate signed read.
        if (pendingNativeMessageId == id && nativeMailDetail == null) return
        if (!unlocked || !NativeInboxPolicy.isSafeId(id) || nativeInbox?.locked == true ||
            nativeInbox?.messages?.none { it.id == id } != false) return
        ordinaryReadGeneration.incrementAndGet()
        pendingNativeMessageId = id
        nativeMailDetail = null
        showNativeMail = true
        if (nativeApiActive) {
            val key=ordinaryDetailKey(nativeInbox!!.currentId,id)
            val cached=ordinaryDetailCache[key]
            val age=SystemClock.elapsedRealtime()-(cached?.first?:0L)
            if(cached!=null && age in 0..120_000L) {
                nativeMailDetail=cached.second
                return
            }
            readMessageViaNativeApi(id)
            return
        }
        nativeReadCommandUnavailable = nativeInbox?.nativeReadSupported != true ||
            !sendNativeMailboxCommand("read_message",id)
        if (nativeReadCommandUnavailable) {
            message = "原生阅读接口尚不可用；不会自动跳转网页登录。可手动选择完整网页。"
        }
    }

    /** Reuse the authorized mailbox-selection command. Never force a WebView navigation. */
    private fun openNativeMailbox(id: String) {
        if (!unlocked || !NativeInboxPolicy.isSafeId(id)) return
        if(nativeDeviceClient.isBound() && !nativeApiActive) {
            message="离线列表不可切换未授权邮箱；请联网刷新。"
            return
        }
        if (nativeApiActive) {
            val item = nativeInbox?.mailboxes?.firstOrNull { it.id == id } ?: return
            nativeListValidator = null
            nativeRequestGeneration.incrementAndGet()
            ordinaryReadGeneration.incrementAndGet()
            nativeApiLoading = false
            getSharedPreferences("orbit_native_device_v1", Context.MODE_PRIVATE).edit()
                .putString("selected_mailbox_id", id).apply()
            nativeInbox = nativeInbox?.copy(currentId = id, currentAddress = item.address,
                locked = item.isProtected, messages = emptyList())
            nativeSearchQuery=""
            nativeCodesOnly=false
            pendingNativeMessageId = null
            nativeMailDetail = null
            showNativeMail = true
            openSection(MailSection.INBOX)
            refreshNativeApi()
            return
        }
        if (sendNativeMailboxCommand("select_mailbox",id)) {
            pendingNativeMessageId = null
            nativeMailDetail = null
            nativeReadCommandUnavailable = false
            showNativeMail = true
            openSection(MailSection.INBOX)
        } else {
            message = "无法在当前会话切换邮箱；请在登录状态有效后重试。"
        }
    }

    private fun deleteNativeOwnedMail(mailbox:String,mailId:String?,password:String,totp:String) {
        val device=nativeDeviceClient.currentId()?:return
        val snapshot=nativeInbox?:return
        if(!unlocked||workspace!=MailWorkspace.ORDINARY||!nativeApiActive||nativeApiLoading||nativeMutationBusy||
            snapshot.mailboxes.none{it.id==mailbox&&!it.isProtected}||
            (mailId!=null&&(snapshot.currentId!=mailbox||!snapshot.nativeReadSupported||nativeMailDetail?.id!=mailId)))return
        val generation=nativeMutationGeneration.incrementAndGet()
        nativeMutationDevice=device
        nativeMutationBusy=true
        nativeMutationNotice="正在等待服务器确认删除…"
        nativeIo.execute{
            val result=if(nativeMutationGeneration.get()!=generation||nativeDeviceClient.currentId()!=device)
                NativeDeviceClient.Response(503,null,"NATIVE_MAIL_DELETE_CANCELLED")
            else nativeDeviceClient.deleteMail(if(mailId==null)"mailbox" else "message",mailbox,mailId,password,totp,device)
            runOnUiThread{
                if(nativeMutationGeneration.get()!=generation)return@runOnUiThread
                nativeMutationBusy=false
                if(!unlocked||workspace!=MailWorkspace.ORDINARY||nativeDeviceClient.currentId()!=device)return@runOnUiThread
                if(result.status==401){rejectNativeReadAuthorization();return@runOnUiThread}
                val value=result.value
                val confirmed=result.status==200&&value!=null&&value.opt("deleted")==true&&
                    value.opt("id")== (mailId?:mailbox)&&value.opt("cleanup_pending")!=true&&
                    (mailId==null||value.opt("mailbox_id")==mailbox)
                val pending=result.status==202&&value!=null&&value.opt("id")==mailbox&&value.opt("cleanup_pending")==true
                nativeMutationNotice=when{
                    confirmed->if(mailId==null)"服务器已确认邮箱删除，正在同步邮箱列表。" else "服务器已确认邮件删除，正在同步收件箱。"
                    pending->"邮箱已停止收件，但服务器路由尚未完成清理；不能视为永久删除成功。"
                    result.status==403->"身份复核或权限验证失败，删除未确认。"
                    else->"删除未获服务器确认（HTTP ${result.status}）。请核对列表，不自动重试。"
                }
                if(confirmed||pending){
                    invalidateAttachmentSave()
                    nativeListValidator=null
                    nativeRequestGeneration.incrementAndGet()
                    ordinaryReadGeneration.incrementAndGet()
                    nativeOfflineCache.cancelPendingWrites()
                    nativeOfflineCache.clear()
                    ordinaryDetailCache.clear()
                    nativeApiLoading=false
                    nativeLastSuccessfulSyncMs=0L
                    if(nativeInbox?.currentId==mailbox){
                        nativeMailDetail=null
                        pendingNativeMessageId=null
                        nativeInbox=nativeInbox?.copy(messages=if(mailId==null)emptyList() else nativeInbox?.messages.orEmpty().filterNot{it.id==mailId},nativeReadSupported=false)
                    }
                }
                refreshNativeApi()
            }
        }
    }

    @Composable
    private fun NativeMailDetailContent(detail: NativeMailDetail) {
        Column(modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal=18.dp,vertical=10.dp),
            verticalArrangement=Arrangement.spacedBy(11.dp)) {
            Row(modifier=Modifier.fillMaxWidth(),
                horizontalArrangement=Arrangement.SpaceBetween,
                verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={
                    invalidateAttachmentSave()
                    ordinaryReadGeneration.incrementAndGet()
                    pendingNativeMessageId=null
                    nativeMailDetail=null
                }) { Text("‹ 返回收件箱") }
                TextButton(onClick={invalidateAttachmentSave();showNativeMail=false}) { Text("完整网页") }
            }
            if(nativeMutationDevice==nativeDeviceClient.currentId()&&nativeMutationNotice.isNotBlank())Text(nativeMutationNotice,style=MaterialTheme.typography.bodySmall)
            OrbitMessageHeading(detail.subject, detail.sender, detail.recipient, detail.receivedAt)
            if (nativeApiActive && nativeInbox?.nativeReadSupported == true) {
                OrbitReaderActionStrip(busy = nativeApiLoading || nativeMutationBusy, onDelete = {
                    NativeMailDeleteConfirm(enabled = !nativeApiLoading && !nativeMutationBusy,
                        label = detail.subject.ifBlank { "（无主题）" }, mailbox = false,
                        onConfirm = { p, t -> deleteNativeOwnedMail(detail.mailboxId, detail.id, p, t) })
                })
            }
            HorizontalDivider()
            val codeCandidate = androidx.compose.runtime.remember(detail.possibleCode, detail.subject, detail.textBody) {
                MailCodeCandidate.find(detail.possibleCode, detail.subject, detail.textBody)
            }
            if (codeCandidate != null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(MailCodeCandidate.label(codeCandidate), style = MaterialTheme.typography.labelMedium)
                            Text(codeCandidate.value, style = MaterialTheme.typography.headlineMedium)
                        }
                        TextButton(onClick = {
                            if (SensitiveMailClipboard.copy(this@MainActivity, ClipData.newPlainText(MailCodeCandidate.clipboardLabel(), codeCandidate.value))) {
                                message = MailCodeCandidate.copiedNotice()
                            }
                        }) { Text(MailCodeCandidate.copyAction()) }
                    }
                }
            }
            NativeMailReadingContent(
                messageKey="ordinary:"+detail.mailboxId+":"+detail.id,
                plainText=detail.textBody,
                htmlBody=detail.htmlBody,
                safeLinks=detail.safeLinks,
                possibleCode=codeCandidate?.value.orEmpty()
            )
            if (nativeApiActive) {
                NativeMailQrPanel(detail)
                NativeAttachmentPanel(detail)
            }
            var actionsExpanded by remember(detail.mailboxId,detail.id){mutableStateOf(false)}
            OrbitSectionHeader("兼容功能",actionsExpanded,{actionsExpanded=!actionsExpanded})
            if(actionsExpanded){
                OutlinedButton(onClick={invalidateAttachmentSave();showNativeMail=false}) {
                    Text("手动打开网站查看原生尚不支持的内容")
                }
            }
        }
    }

    @Composable
    private fun NativeAttachmentPanel(detail:NativeMailDetail) {
        val scope=rememberCoroutineScope()
        var busy by androidx.compose.runtime.remember(detail){mutableStateOf(false)}
        var result by androidx.compose.runtime.remember(detail){mutableStateOf<NativeAttachmentList?>(null)}
        var notice by androidx.compose.runtime.remember(detail){mutableStateOf("")}
        OutlinedButton(enabled=!busy,onClick={
            val device=nativeDeviceClient.currentId()
            if(device!=null&&unlocked&&nativeApiActive&&nativeMailDetail===detail){
                val generation=ordinaryReadGeneration.get()
                busy=true;notice="";result=null
                scope.launch{
                    val r=withContext(Dispatchers.IO){nativeDeviceClient.fetch("/api/account/native-device/mailboxes/${detail.mailboxId}/messages/${detail.id}/attachments")}
                    if(!unlocked||ordinaryReadGeneration.get()!=generation||nativeMailDetail!==detail||nativeDeviceClient.currentId()!=device)return@launch
                    busy=false
                    if(r.status==401){rejectNativeReadAuthorization();return@launch}
                    result=if(r.status==200)NativeAttachmentPolicy.list(r.value,detail.mailboxId,detail.id) else null
                    notice=if(result==null)"附件服务暂不可用；未确认附件数量。" else ""
                }
            }
        }){Text(if(busy)"查询附件…" else "查看附件")}
        if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
        result?.let{list->
            if(!list.retained)Text("此邮件没有已保存的附件清单（历史邮件或存储未启用）。",style=MaterialTheme.typography.bodySmall)
            else {
                if(list.files.isEmpty())Text(if(list.omitted==0)"无附件" else "没有符合保存限制的附件")
                if(list.omitted>0)Text("另有 ${list.omitted} 件未保存（大小或数量限制）",style=MaterialTheme.typography.bodySmall)
                list.files.forEach{file->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){Text(file.name,maxLines=2);Text("${file.size} B",style=MaterialTheme.typography.labelSmall)}
                        TextButton(enabled=!attachmentSaving,onClick={saveNativeAttachment(detail,file)}){Text(if(attachmentSaving)"保存中…" else "保存")}
                    }
                }
                Text("附件未经恶意软件扫描，不自动打开。",style=MaterialTheme.typography.labelSmall)
            }
        }
    }

    @Composable
    private fun NativeMailQrPanel(detail: NativeMailDetail) {
        val scope = rememberCoroutineScope()
        var busy by androidx.compose.runtime.remember(detail) { mutableStateOf(false) }
        var status by androidx.compose.runtime.remember(detail) { mutableStateOf("") }
        var results by androidx.compose.runtime.remember(detail) { mutableStateOf(emptyList<String>()) }
        val traditional = MailCodeCandidate.isTraditionalChinese()
        OutlinedButton(enabled=!busy, onClick={
            val device = nativeDeviceClient.currentId()
            if (unlocked && nativeApiActive && device != null && nativeMailDetail === detail &&
                NativeInboxPolicy.isSafeId(detail.mailboxId) && NativeInboxPolicy.isSafeId(detail.id)) {
                val generation = ordinaryReadGeneration.get()
                busy = true
                results = emptyList()
                status = ""
                scope.launch {
                    try {
                        val (response, decoded) = withContext(Dispatchers.IO) {
                            val r = nativeDeviceClient.fetch("/api/account/native-device/mailboxes/${detail.mailboxId}/messages/${detail.id}/qr-images")
                            val value = r.value
                            val codes = if (r.status == 200 && value != null &&
                                value.optString("id") == detail.id && value.optString("mailbox_id") == detail.mailboxId)
                                NativeMailQrDecoder.decode(value.optJSONArray("qr_images")) else emptyList()
                            r to codes
                        }
                        if (!unlocked || !nativeApiActive || nativeMailDetail !== detail ||
                            ordinaryReadGeneration.get() != generation || nativeDeviceClient.currentId() != device) return@launch
                        if (response.status == 401) {
                            rejectNativeReadAuthorization()
                            return@launch
                        }
                        if (response.status == 423) {
                            invalidateAttachmentSave()
                            ordinaryReadGeneration.incrementAndGet()
                            ordinaryDetailCache.clear()
                            pendingNativeMessageId = null
                            nativeMailDetail = null
                            refreshNativeApi()
                            return@launch
                        }
                        val validResponse = response.status == 200 &&
                            response.value?.optString("id") == detail.id &&
                            response.value?.optString("mailbox_id") == detail.mailboxId
                        if (validResponse) {
                            results = decoded
                            status = if (decoded.isEmpty()) {
                                if (traditional) "未辨識到內嵌二維碼" else "未识别到内嵌二维码"
                            } else {
                                if (traditional) "已辨識；內容不代表來源可信，不會自動開啟。" else "已识别；内容不代表来源可信，不会自动打开。"
                            }
                        } else status = if (traditional) "二維碼讀取失敗" else "二维码读取失败"
                    } finally { busy = false }
                }
            }
        }) { Text(if (traditional) "辨識郵件內嵌二維碼" else "识别邮件内嵌二维码") }
        if (busy) LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
        if (status.isNotEmpty()) Text(status, style=MaterialTheme.typography.bodySmall)
        results.forEach { decoded ->
            Card(modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    SelectionContainer { Text(decoded, style=MaterialTheme.typography.bodyMedium) }
                    TextButton(onClick={
                        if (unlocked && nativeApiActive && nativeMailDetail === detail) {
                            SensitiveMailClipboard.copy(this@MainActivity, ClipData.newPlainText("QR", decoded))
                        }
                    }) { Text(MailCodeCandidate.copyAction()) }
                }
            }
        }
    }

    @Composable
    private fun NativePrivateMailRegistration(mailbox: AdminNativeMailbox, detail: AdminNativeDetail) {
        if (!mailbox.privateMailbox || !AdminNativeModels.validId(detail.id)) return
        val scope = rememberCoroutineScope()
        var expanded by remember(mailbox.id,detail.id){mutableStateOf(false)}
        var busy by remember(mailbox.id,detail.id){mutableStateOf(false)}
        var context by remember(mailbox.id,detail.id){mutableStateOf<JSONObject?>(null)}
        var service by remember(mailbox.id,detail.id){mutableStateOf("")}
        var showPicker by remember(mailbox.id,detail.id){mutableStateOf(false)}
        var showManual by remember(mailbox.id,detail.id){mutableStateOf(false)}
        var recordQuery by remember(mailbox.id,detail.id){mutableStateOf("")}
        var chosen by remember(mailbox.id,detail.id){mutableStateOf<String?>(null)}
        var confirmUnlink by remember(mailbox.id,detail.id){mutableStateOf(false)}
        var notice by remember(mailbox.id,detail.id){mutableStateOf("")}
        val path="/api/admin/pieterj-productivity/messages/${detail.id}/registration"
        fun current():Boolean=unlocked && adminAuthenticated && workspace==MailWorkspace.ADMIN &&
            activeSection==MailSection.ADMIN && adminMessagesLoaded && !adminInboxLoading &&
            adminSelectedMailbox?.id==mailbox.id && adminSelectedMailbox?.privateMailbox==true &&
            adminSelectedMessageId==detail.id && adminSelectedMessage===detail
        fun verified(reply:NativeAdminClient.Reply):JSONObject?=reply.value?.takeIf{
            val msg=it.optJSONObject("message")
            reply.status==200 && msg?.optString("id")==detail.id &&
                msg?.optString("mailbox_id")==mailbox.id && it.optJSONArray("registrations")!=null
        }
        fun request(action:String?=null, value:String="") {
            if(!current()||busy||(action!=null&&context==null))return
            val epoch=nativeAdminClient.requestEpoch()
            val generation=adminDetailReadGeneration.get()
            fun same()=current() && generation==adminDetailReadGeneration.get() && epoch==nativeAdminClient.requestEpoch()
            val previous=context
            busy=true;notice=""
            if(action==null)context=null
            scope.launch {
                try {
                    if(!same())return@launch
                    if(action!=null){
                        val body=JSONObject().put("action",action)
                        when(action){
                            "create"->body.put("service",value)
                            "link"->body.put("registration_id",value)
                            "unlink"->Unit
                            else->return@launch
                        }
                        context=null
                        val written=withContext(Dispatchers.IO){nativeAdminClient.post(path,body,epoch)}
                        if(!same())return@launch
                        val data=written.value
                        val linked=data?.optString("linked_registration_id").orEmpty()
                        val accepted=when(action){
                            "create"->written.status==201 && AdminNativeModels.validId(linked) &&
                                data?.optJSONObject("registration")?.optString("id")==linked
                            "link"->written.status==200 && linked==value
                            else->written.status==200 && data?.has("linked_registration_id")==true &&
                                data?.isNull("linked_registration_id")==true
                        }
                        if(!accepted){
                            notice=if(written.status in 401..403)"管理员权限已失效，请重新登录。"
                                else "未收到操作确认。请重新读取记录，不要直接重试提交。"
                            return@launch
                        }
                        notice="服务器已确认修改。"
                    }
                    val read=withContext(Dispatchers.IO){nativeAdminClient.get(path,epoch)}
                    if(!same())return@launch
                    val checked=verified(read)
                    context=checked
                    if(checked==null)notice=if(action!=null)"服务器已确认修改，但未能重新读取。"
                        else if(read.status in 401..403)"管理员权限已失效，请重新登录。"
                        else "该邮件的注册关联暂不可用。"
                    else if(previous==null&&service.isBlank())service=checked.optJSONObject("message")
                        ?.optString("suggested_service").orEmpty().take(120)
                } catch (cancelled:kotlin.coroutines.cancellation.CancellationException) {
                    throw cancelled
                } catch (_:Exception) {
                    if(same()) { context=null;notice="未能确认关联状态，请重新读取。" }
                } finally { if(same())busy=false }
            }
        }
        OrbitSectionHeader("从邮件生成 / 关联注册记录",expanded,{
            expanded=!expanded
            if(expanded && context==null && notice.isBlank() && !busy)request()
        })
        if(!expanded)return
        if(busy)LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
        if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
        val loaded=context
        if(loaded==null){
            if(!busy)TextButton(onClick={request()}){Text("重新读取关联")}
            return
        }
        val m=loaded.optJSONObject("message")
        val linked=if(m?.isNull("linked_registration_id")!=false)"" else m?.optString("linked_registration_id").orEmpty()
        Text(if(linked.isBlank())"尚未关联" else "已关联同邮箱的注册记录",style=MaterialTheme.typography.bodySmall)
        val suggested = m?.optString("suggested_service").orEmpty().trim()
            .takeIf { it.isNotBlank() && it.length <= 120 && !it.contains("://") && !it.contains('@') && !it.any(Char::isISOControl) }
        val options = OrbitRegistrationChoices.read(loaded.optJSONArray("registrations"))
        if(options.isNotEmpty()) TextButton(enabled=!busy,onClick={
            recordQuery=""; chosen=null; showPicker=true
        }){Text("选择已有记录（${options.size}）")}
        if(showPicker) {
            val matches=OrbitRegistrationChoices.search(options,recordQuery)
            val selected=matches.firstOrNull { it.id == chosen }
            AlertDialog(onDismissRequest={showPicker=false},title={Text("选择本邮箱的注册记录")},text={
                Column {
                    OutlinedTextField(value=recordQuery,onValueChange={recordQuery=it.take(80);chosen=null},
                        modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("搜索平台或来源")})
                    if(matches.isEmpty())Text("没有匹配记录",Modifier.padding(vertical=12.dp))
                    LazyColumn(Modifier.heightIn(max=230.dp)){
                        items(matches,key={it.id}){ option ->
                            Row(Modifier.fillMaxWidth().clickable { chosen=option.id }.padding(vertical=2.dp),
                                verticalAlignment=Alignment.CenterVertically){
                                RadioButton(selected=chosen==option.id,onClick={chosen=option.id})
                                Column(Modifier.weight(1f)){
                                    Text(option.service,maxLines=2,overflow=TextOverflow.Ellipsis)
                                    if(option.source.isNotBlank())Text(option.source,style=MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },confirmButton={
                TextButton(enabled=!busy&&selected!=null&&current(),onClick={
                    val id=selected?.id ?: return@TextButton
                    showPicker=false;request("link",id)
                }){Text("确认关联")}
            },dismissButton={TextButton(onClick={showPicker=false}){Text("取消")}})
        }
        if(suggested!=null && linked.isBlank())TextButton(enabled=!busy,onClick={service=suggested;showManual=true}){
            Text("采用建议："+suggested,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        OrbitSectionHeader("新建注册记录",showManual,{showManual=!showManual})
        if(showManual){
            OutlinedTextField(value=service,onValueChange={service=it.take(120)},singleLine=true,
                modifier=Modifier.fillMaxWidth(),label={Text("平台 / 服务（不要输入密码或验证码）")},enabled=!busy)
            TextButton(enabled=!busy&&service.isNotBlank()&&!service.contains("://"),
                onClick={request("create",service.trim())}){Text("登记并关联")}
        }
        if(linked.isNotBlank())TextButton(enabled=!busy,onClick={confirmUnlink=true}){Text("解除关联")}
        if(confirmUnlink)AlertDialog(onDismissRequest={confirmUnlink=false},title={Text("解除邮件关联？")},
            text={Text("仅解除这封邮件与注册记录的关联，不删除邮件或注册记录。")},
            confirmButton={TextButton(onClick={confirmUnlink=false;request("unlink")}){Text("解除关联")}},
            dismissButton={TextButton(onClick={confirmUnlink=false}){Text("取消")}})
    }

    @Composable
    private fun NativeAdminMailQrPanel(mailbox: AdminNativeMailbox, detail: AdminNativeDetail) {
        val scope = rememberCoroutineScope()
        var busy by androidx.compose.runtime.remember(mailbox.id,mailbox.privateMailbox,detail) { mutableStateOf(false) }
        var status by androidx.compose.runtime.remember(mailbox.id,mailbox.privateMailbox,detail) { mutableStateOf("") }
        var results by androidx.compose.runtime.remember(mailbox.id,mailbox.privateMailbox,detail) { mutableStateOf(emptyList<String>()) }
        val traditional = MailCodeCandidate.isTraditionalChinese()
        fun current(): Boolean = unlocked && workspace == MailWorkspace.ADMIN &&
            activeSection == MailSection.ADMIN && adminAuthenticated && adminMessagesLoaded &&
            !adminInboxLoading && adminSelectedMessage === detail &&
            adminSelectedMessageId == detail.id && adminSelectedMailbox?.id == mailbox.id &&
            adminSelectedMailbox?.privateMailbox == mailbox.privateMailbox
        OutlinedButton(enabled=!busy && current(), onClick={
            if (current() && AdminNativeModels.validId(mailbox.id) && AdminNativeModels.validId(detail.id)) {
                val generation = adminDetailReadGeneration.get()
                val epoch = nativeAdminClient.requestEpoch()
                val realm = if(mailbox.privateMailbox) "pieterj-mail" else "ordinary-inbox"
                busy = true
                results = emptyList()
                status = ""
                scope.launch {
                    try {
                        val (reply, decoded) = withContext(Dispatchers.IO) {
                            val r = nativeAdminClient.get("/api/admin/$realm/mailboxes/${mailbox.id}/messages/${detail.id}/qr-images", epoch)
                            val valid = r.status == 200 && r.value?.optString("id") == detail.id &&
                                r.value?.optString("mailbox_id") == mailbox.id && r.value?.optJSONArray("qr_images") != null
                            r to if(valid) NativeMailQrDecoder.decode(r.value?.optJSONArray("qr_images")) else emptyList()
                        }
                        if (!current() || generation != adminDetailReadGeneration.get() ||
                            epoch != nativeAdminClient.requestEpoch()) return@launch
                        if (reply.status == 401 || reply.status == 403) {
                            results = emptyList()
                            lock()
                            return@launch
                        }
                        if (reply.status == 404 || reply.status == 423) {
                            adminDetailCache.clear()
                            openNativeAdminMailbox(mailbox)
                            return@launch
                        }
                        val valid = reply.status == 200 && reply.value?.optString("id") == detail.id &&
                            reply.value?.optString("mailbox_id") == mailbox.id && reply.value?.optJSONArray("qr_images") != null
                        if (valid) {
                            results = decoded
                            status = if(decoded.isEmpty()) {
                                if(traditional) "未辨識到內嵌二維碼" else "未识别到内嵌二维码"
                            } else {
                                if(traditional) "已辨識；請核對來源，不會自動開啟。" else "已识别；请核对来源，不会自动打开。"
                            }
                        } else status = if(traditional) "二維碼讀取失敗" else "二维码读取失败"
                    } finally { busy=false }
                }
            }
        }) { Text(if(traditional) "辨識郵件內嵌二維碼" else "识别邮件内嵌二维码") }
        if(busy) LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
        if(status.isNotEmpty()) Text(status,style=MaterialTheme.typography.bodySmall)
        if(current()) results.forEach { decoded ->
            Card(modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    SelectionContainer { Text(decoded,style=MaterialTheme.typography.bodyMedium) }
                    TextButton(onClick={
                        if(current()) SensitiveMailClipboard.copy(this@MainActivity,ClipData.newPlainText("QR",decoded))
                    }) { Text(MailCodeCandidate.copyAction()) }
                }
            }
        }
    }

    @Composable
    private fun NativeMailLoadingContent() {
        Column(modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=12.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            TextButton(onClick={
                invalidateAttachmentSave()
                ordinaryReadGeneration.incrementAndGet()
                pendingNativeMessageId=null
                nativeMailDetail=null
            }) { Text("‹ 返回收件箱") }
            if (!nativeReadCommandUnavailable)
                LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
            Text(if (nativeReadCommandUnavailable) "原生邮件阅读暂不可用"
                else "正在读取邮件…",
                style=MaterialTheme.typography.titleMedium)
            Text(if (nativeReadCommandUnavailable)
                "当前无法读取正文。可返回收件箱重试，或在网页阅读。"
                else "正在使用当前邮箱授权。",
                style=MaterialTheme.typography.bodySmall)
            TextButton(onClick={invalidateAttachmentSave();showNativeMail=false}) { Text("完整网页阅读") }
        }
    }

    @Composable
    private fun MailAvatar(label: String, sizeDp: Int = 44) {
        OrbitLetterAvatar(label, sizeDp)
    }

    /** Ordinary website account data is a separate identity from the native P-256 grant. */
    private fun refreshAccountOverview() {
        if (!unlocked || workspace != MailWorkspace.ORDINARY || accountOverviewBusy) return
        val generation = accountOverviewGeneration.incrementAndGet()
        val epoch = accountOverviewClient.epoch()
        accountOverviewBusy = true
        accountOverviewError = ""
        accountOverviewIo.execute {
            val status = accountOverviewClient.read("/api/account/status",epoch)
            val authenticated = status.status==200 &&
                status.value?.optBoolean("authenticated")==true
            val upgrade = if(authenticated)
                accountOverviewClient.read("/api/upgrade/status",epoch) else null
            val closure = if(authenticated)
                accountOverviewClient.read("/api/account/closure/options",epoch) else null
            val parsed = if(authenticated)
                NativeAccountOverviewModels.read(status.value,
                    upgrade?.value?.takeIf { upgrade.status==200 },
                    closure?.value?.takeIf { closure.status==200 }) else null
            runOnUiThread {
                if(!unlocked || workspace != MailWorkspace.ORDINARY ||
                    accountOverviewGeneration.get()!=generation) return@runOnUiThread
                accountOverviewBusy=false
                accountOverview=parsed
                accountOverviewError=when {
                    !authenticated -> "普通网页登录账号未验证；本机设备授权不等于会员身份。"
                    upgrade?.status != 200 -> "账号已核验；额度服务不可用，未猜测剩余。"
                    else -> ""
                }
            }
        }
    }

    private fun openAccountOverview(friendsFirst:Boolean=false) {
        if(!unlocked || workspace!=MailWorkspace.ORDINARY) return
        accountFriendsEntry=friendsFirst
        showNativeAccountDetails=true
        refreshAccountOverview()
    }

    @Composable
    private fun NativeAccountDetailDialog() {
        val device = nativeDeviceClient.currentId()
        NativeAccountOverviewDialog(
            data=accountOverview,loading=accountOverviewBusy,
            error=accountOverviewError,
            onRefresh=::refreshAccountOverview,
            onDismiss={showNativeAccountDetails=false},
            onClosure={
                showNativeAccountDetails=false
                showNativeClosureInfo=true
            },
            internalMailStatus={
                NativeInternalMailStatusPanel(device,
                    isCurrent={unlocked && workspace==MailWorkspace.ORDINARY && showNativeAccountDetails && nativeDeviceClient.currentId()==device},
                    fetch={nativeDeviceClient.fetch("/api/account/native-device/internal-mail/status")},
                    operate={op,data,pwd,otp->if(device==null)NativeDeviceClient.Response(401,null,"NATIVE_INTERNAL_DEVICE_REQUIRED")else nativeDeviceClient.internalMail(op,data,device,pwd,otp)},
                    openFriendsFirst=accountFriendsEntry)
            }
        )
    }

    @Composable
    private fun NativeAccountClosureInfo() {
        val current=accountOverview
        AlertDialog(onDismissRequest={showNativeClosureInfo=false},
            title={Text("注销账号 · 二次验证要求")},
            text={
                Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Text("服务器账号："+(current?.closureEmail ?: "未提供"),
                        style=MaterialTheme.typography.bodySmall)
                    Text("可用验证方式："+(current?.closureMethods?.joinToString("、") ?: "未核验"),
                        style=MaterialTheme.typography.bodySmall)
                    Text("冷静期："+
                        (current?.closureCoolingMs?.let { (it/86400000L).toString()+" 天" } ?: "未核验"),
                        style=MaterialTheme.typography.bodySmall)
                    Text("申请后可关闭邮箱、失去套餐与字符奖励，且可能无法用同一邮箱重新注册。须完成密码/2FA、邮箱原文和不可逆确认。此只读页不会提交注销申请。",
                        style=MaterialTheme.typography.bodySmall,
                        color=MaterialTheme.colorScheme.error)
                    Text("完整注销提交需要经过单独审查的原生二次验证流程；当前不借管理员权限执行。",
                        style=MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton={TextButton(onClick={showNativeClosureInfo=false}){Text("返回")}}
        )
    }

    @Composable
    @OptIn(ExperimentalMaterial3Api::class)
    private fun NativeInboxContent(snapshot: NativeInboxSnapshot, showMailboxes: Boolean) {
        if(showOrdinaryMailSearch&&unlocked&&workspace==MailWorkspace.ORDINARY&&nativeApiActive&&nativeDeviceClient.isBound()){
            val device=remember{nativeDeviceClient.currentId()}
            AdminMailSearchDialog(ordinaryMode=true,
                load={query,_->val reply=nativeDeviceClient.searchMail(query,device);NativeAdminClient.Reply(reply.status,reply.value,reply.error)},
                stillAuthorized={showOrdinaryMailSearch&&unlocked&&workspace==MailWorkspace.ORDINARY&&nativeApiActive&&device!=null&&device==nativeDeviceClient.currentId()&&activeSection in listOf(MailSection.INBOX,MailSection.MAILBOXES)},
                onDismiss={showOrdinaryMailSearch=false},onUnauthorized={showOrdinaryMailSearch=false;rejectNativeReadAuthorization()},
                formatTime={formatNativeMessageTime(it)},onOpen={item->
                    if(showOrdinaryMailSearch&&unlocked&&workspace==MailWorkspace.ORDINARY&&nativeApiActive&&!nativeApiLoading&&!nativeMutationBusy&&device!=null&&device==nativeDeviceClient.currentId()&&nativeInbox?.mailboxes?.any{it.id==item.mailboxId&&!it.isProtected}==true){
                        showOrdinaryMailSearch=false;openNativeMailbox(item.mailboxId);true
                    }else false
                })
        }
        var searchExpanded by remember(showMailboxes,snapshot.currentId) { mutableStateOf(false) }
        BackHandler(enabled=searchExpanded){searchExpanded=false;nativeSearchQuery=""}
        var compactInbox by remember(showMailboxes,snapshot.currentId) { mutableStateOf(true) }
        val query = nativeSearchQuery.trim()
        val refreshInbox:()->Unit={
            if(unlocked&&workspace==MailWorkspace.ORDINARY&&!nativeApiLoading&&!nativeMutationBusy&&!snapshot.busy){
                if(nativeDeviceClient.isBound())refreshNativeApi() else sendNativeMailboxCommand("refresh")
            }
        }
        val mailboxes = androidx.compose.runtime.remember(snapshot.mailboxes, query) {
            val rows=snapshot.mailboxes.distinctBy { it.id }
            if (query.isEmpty()) rows else rows.filter { it.address.contains(query,ignoreCase=true) }
        }
        val mails = androidx.compose.runtime.remember(snapshot.messages, query, nativeCodesOnly) {
            snapshot.messages.distinctBy { it.id }.filter {
                NativeInboxFilter.matches(it.sender, it.subject, query, nativeCodesOnly)
            }
        }
        Column(modifier=Modifier.fillMaxSize()) {
            if (!searchExpanded) OrbitMailboxHeader(
                address = snapshot.currentAddress,
                count = if (showMailboxes) mailboxes.size else mails.size,
                managing = showMailboxes,
                refreshing = nativeApiLoading || nativeMutationBusy || snapshot.busy,
                onAccount = { openAccountOverview() },
                onRefresh = refreshInbox,
                onSwitch = {
                    if (showMailboxes) openSection(MailSection.INBOX)
                    else openSection(MailSection.MAILBOXES)
                },
                onCreate = { requestMailboxCreation(snapshot) }
            )
            if (nativeApiLoading||nativeMutationBusy) LinearProgressIndicator(
                modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp))
            if(nativeMutationDevice==nativeDeviceClient.currentId()&&nativeMutationNotice.isNotBlank())Row(Modifier.fillMaxWidth().padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
                Text(nativeMutationNotice,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={nativeMutationNotice=""}){Text("关闭")}
            }
            OrbitSearchToolbar(
                managing = showMailboxes, expanded = searchExpanded, query = query,
                canSearchAll = nativeApiActive && nativeDeviceClient.isBound(),
                busy = nativeApiLoading || nativeMutationBusy,
                canFilter = !showMailboxes && !snapshot.locked, codesOnly = nativeCodesOnly,
                onToggle = {
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) nativeSearchQuery = ""
                },
                onSearchAll = { showOrdinaryMailSearch = true },
                onCodes = { nativeCodesOnly = !nativeCodesOnly },
                compact = compactInbox,
                onDensity = if (showMailboxes) null else ({ compactInbox = !compactInbox })
            )
            if(searchExpanded || query.isNotEmpty()) {
            OutlinedTextField(
                value=nativeSearchQuery,
                onValueChange={nativeSearchQuery=it.take(80)},
                label={Text(if(showMailboxes) "搜索邮箱地址" else "搜索当前邮箱元数据")},
                leadingIcon={Icon(painterResource(R.drawable.ic_mail),contentDescription=null)},
                trailingIcon={if (nativeSearchQuery.isNotEmpty()) TextButton(onClick={nativeSearchQuery=""}) { Text("清除") }},
                shape=RoundedCornerShape(24.dp),
                singleLine=true,
                modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp)
            )

                if(!showMailboxes) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected=query.startsWith("from:",true),onClick={nativeSearchQuery="from:"},label={Text("发件人")})
                        FilterChip(selected=query.startsWith("subject:",true),onClick={nativeSearchQuery="subject:"},label={Text("主题")})
                    }
                    Text("仅搜索当前已加载邮件的发件人和主题",Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.labelSmall)
                }
            }
            if (!showMailboxes && !snapshot.locked && nativeCodesOnly) Text(
                if(MailCodeCandidate.isTraditionalChinese()) "僅依主旨篩選，可能遺漏郵件。" else "仅按主题筛选，可能遗漏邮件。",
                modifier=Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.labelSmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
            if (searchExpanded) {
                Text(if (showMailboxes) "已保存邮箱 · ${mailboxes.size}" else "当前邮箱 · ${mails.size} 封",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
            if (showMailboxes) {
                PullToRefreshBox(isRefreshing=nativeApiLoading||snapshot.busy,onRefresh=refreshInbox,modifier=Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(modifier=Modifier.fillMaxSize(),
                    contentPadding=PaddingValues(horizontal=12.dp,vertical=8.dp),
                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    items(mailboxes,key={it.id}) { mailbox ->
                        Card(modifier=Modifier.fillMaxWidth()
                            .clickable { openNativeMailbox(mailbox.id) },
                            shape=RoundedCornerShape(16.dp),
                            colors=CardDefaults.cardColors(
                                containerColor=if(mailbox.id==snapshot.currentId)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.46f))) {
                            Row(modifier=Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                MailAvatar(mailbox.address,38)
                                Spacer(Modifier.padding(horizontal=6.dp))
                                Column(modifier=Modifier.weight(1f),
                                    verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                    Text(mailbox.address,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        style=MaterialTheme.typography.titleSmall)
                                    Text(when {
                                        mailbox.id==snapshot.currentId -> "当前邮箱"
                                        mailbox.isProtected -> "受保护邮箱"
                                        else -> "点击打开"
                                    },style=MaterialTheme.typography.labelSmall,
                                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick={copyMailboxAddress(mailbox.address)}) {
                                    Text("复制")
                                }
                                if(nativeApiActive&&!mailbox.isProtected)NativeMailDeleteConfirm(enabled=!nativeApiLoading&&!nativeMutationBusy,label=mailbox.address,mailbox=true,compact=true,onConfirm={p,t->deleteNativeOwnedMail(mailbox.id,null,p,t)})
                            }
                        }
                    }
                    item {
                        Column(modifier=Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(onClick={ requestMailboxCreation(snapshot) },
                                modifier=Modifier.fillMaxWidth()) {
                                Text(if (nativeApiActive) "＋ 网页授权创建邮箱"
                                     else "＋ 创建邮箱")
                            }
                            TextButton(onClick={
                                navigateTo("https://inbox.kango99w.de/?orbit_app=android#orbit-create")
                            }) { Text("受保护设置及高级管理（网页授权）") }
                        }
                    }
                }
                }
            } else if (snapshot.locked) {
                Column(modifier=Modifier.fillMaxWidth().padding(22.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text("此邮箱已启用额外保护",style=MaterialTheme.typography.titleMedium)
                    Text("需完成网站原有的邮箱解锁验证才能读取邮件。")
                    Button(onClick={invalidateAttachmentSave();showNativeMail=false}) { Text("验证并解锁邮箱") }
                }
            } else if (snapshot.messages.isEmpty()) {
                PullToRefreshBox(isRefreshing=nativeApiLoading||snapshot.busy,onRefresh=refreshInbox,modifier=Modifier.weight(1f).fillMaxWidth()) {
                Column(modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Spacer(Modifier.height(24.dp))
                    Icon(painterResource(R.drawable.ic_mail),contentDescription=null,
                        tint=MaterialTheme.colorScheme.primary)
                    Text(if(snapshot.locked)"邮箱需解锁" else if(nativeApiLoading)
                        "正在与服务器同步…" else if(!snapshot.nativeReadSupported)
                        "邮件列表未核验" else "暂无邮件",
                        style=MaterialTheme.typography.titleLarge)
                    Text(if(!snapshot.nativeReadSupported)
                        nativeApiNotice.ifBlank {
                            "尚未确认服务器邮件列表；离线历史不等于收件箱为空。"
                        } else "服务器已确认当前账号下该邮箱的邮件列表为空。"+
                            "管理员邮箱请从独立管理员入口进入。",
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick={
                        if (nativeDeviceClient.isBound()) refreshNativeApi()
                        else sendNativeMailboxCommand("refresh")
                    }) {
                        Text("检查新邮件")
                    }
                }
                }
            } else if (mails.isEmpty()) {
                PullToRefreshBox(isRefreshing=nativeApiLoading||snapshot.busy,onRefresh=refreshInbox,modifier=Modifier.weight(1f).fillMaxWidth()) {
                Column(modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("没有匹配的邮件",style=MaterialTheme.typography.titleMedium)
                    Text("请调整搜索词或关闭验证码筛选。",style=MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick={nativeSearchQuery=""; nativeCodesOnly=false}) { Text("清除筛选") }
                }
                }
            } else {
                PullToRefreshBox(isRefreshing=nativeApiLoading||snapshot.busy,onRefresh=refreshInbox,modifier=Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(mails,key={it.id},contentType={ "mail" }) { mail ->
                        OrbitInboxMailRow(sender=mail.sender,subject=mail.subject,
                            receivedAt=mail.receivedAt,unread=null,
                            possibleCode=NativeInboxFilter.matches(mail.sender,mail.subject,"",true),
                            historical=!snapshot.nativeReadSupported,
                            enabled=snapshot.nativeReadSupported,
                            onOpen={openNativeMessage(mail.id)},compact=compactInbox,
                            avatar={MailAvatar(mail.sender,42)})
                    }
                }
                }
            }
        }
    }

    @Composable
    private fun NativeLoginContent() {
        Column(
            modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(18.dp))
            Text("Orbit Mail", style = MaterialTheme.typography.headlineLarge)
            Text("普通账号登录", style = MaterialTheme.typography.titleLarge)
            Text("这是 Android 原生登录页。密码和动态验证码仅用于本次验证，后续由本机 Keystore 私钥签名读取邮件；不依赖网页登录 Cookie。",
                style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = nativeLoginEmail,
                onValueChange = { nativeLoginEmail = it.take(320) },
                label = { Text("邮箱账号") },
                enabled = !nativeLoginBusy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = nativeLoginPassword,
                onValueChange = { nativeLoginPassword = it.take(128) },
                label = { Text("账号密码") },
                visualTransformation = PasswordVisualTransformation(),
                enabled = !nativeLoginBusy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = nativeLoginTotp,
                onValueChange = { nativeLoginTotp = it.filter(Char::isDigit).take(8) },
                label = { Text("2FA 动态码（仅开启 2FA 时填写）") },
                enabled = !nativeLoginBusy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (nativeLoginError.isNotBlank()) {
                Text(nativeLoginError, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = ::submitNativeLogin,
                enabled = !nativeLoginBusy && nativeLoginEmail.isNotBlank() &&
                    nativeLoginPassword.length >= 8,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (nativeLoginBusy) "正在安全验证…" else "登录并绑定这台设备")
            }
            Text("这里只允许普通账号绑定 account_mail_read 权限，不能取得管理员权限。",
                style = MaterialTheme.typography.labelSmall)
            OutlinedButton(enabled = !nativeLoginBusy, onClick = {
                nativeLoginPassword = ""
                nativeLoginTotp = ""
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://inbox.kango99w.de/"))
                        .addCategory(Intent.CATEGORY_BROWSABLE))
                } catch (_: ActivityNotFoundException) {
                    nativeLoginError = "没有可用浏览器，请手动打开官方邮箱网站。"
                } catch (_: SecurityException) {
                    nativeLoginError = "系统限制浏览器启动，请手动打开官方邮箱网站。"
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("使用系统浏览器打开邮箱") }
            Text("原生接口尚未上线或暂不可用时，可独立使用网页邮箱；浏览器会话不会自动绑定本机设备。",
                style = MaterialTheme.typography.labelSmall)
            OutlinedButton(
                enabled = !nativeLoginBusy,
                onClick = {
                    // One-time signup must retain the first-party Turnstile and
                    // invitation-capacity checks; no native bypass is offered.
                    nativeLoginPassword = ""
                    nativeLoginTotp = ""
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://inbox.kango99w.de/?register=1"))
                            .addCategory(Intent.CATEGORY_BROWSABLE))
                    } catch (_: ActivityNotFoundException) {
                        nativeLoginError = "设备没有可用浏览器；请手动打开官方注册网站。"
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("创建普通账号 · 首次验证注册") }
            Text("注册时会打开官方注册页完成人机验证。完成后返回本软件，使用新账号进行原生登录。",
                style = MaterialTheme.typography.labelSmall)
            HorizontalDivider()
            OutlinedButton(
                enabled = !nativeLoginBusy,
                onClick = {
                    nativeLoginPassword = ""
                    nativeLoginTotp = ""
                    nativeLoginError = ""
                    openSection(MailSection.ADMIN)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("进入管理员账号入口（独立认证）") }
        }
    }

    @Composable
    private fun NativeMailboxLanding(showMailboxes: Boolean) {
        var deviceOptions by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            Icon(
                painterResource(if (showMailboxes) R.drawable.ic_folder else R.drawable.ic_mail),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(if (showMailboxes) "我的邮箱" else "收件箱",
                style = MaterialTheme.typography.headlineSmall)
            Text("完成同步后即可查看邮件。", style = MaterialTheme.typography.bodyMedium)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text(if (nativeApiLoading) "正在同步…" else "尚未确认服务器邮件列表", style = MaterialTheme.typography.titleMedium)
                    if (nativeApiNotice.isNotBlank())
                        Text(nativeApiNotice, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = ::refreshNativeApi, enabled = !nativeApiLoading,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(if (nativeApiLoading) "正在同步…" else "重新同步收件箱")
                    }
                    OrbitSectionHeader("设备与授权",deviceOptions,{deviceOptions=!deviceOptions})
                    if(deviceOptions) OutlinedButton(onClick = ::revokeNativeDeviceOnServer,
                        enabled = nativeDeviceClient.isBound() && !nativeApiLoading,
                        modifier = Modifier.fillMaxWidth()) { Text("设备安全解绑") }
                }
            }
        }
    }

    /** Public tools intentionally never join ordinary/admin session scopes. */
    private fun openAvenqirTools() {
        if (!unlocked) return
        showTools = false
        AvenqirPasskeyBrowserTab(this, canOpen = { unlocked }).chooseAndOpen(AvenqirBrowserDestination.HOME)
    }

    private fun openAvenqirCompatibility() {
        if (!unlocked || isFinishing || isDestroyed) return
        showTools = false
        avenqirVisit.launch(Intent(this, AvenqirActivity::class.java))
    }

    private fun selectAvenqirBrowser() {
        if (!unlocked || isFinishing || isDestroyed) return
        AvenqirPasskeyBrowserTab(this, canOpen = { unlocked }).settings()
    }

    @Composable
    private fun MailToolsDialog() {
        AlertDialog(
            onDismissRequest = { showTools = false },
            title = { Text("管理工具") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("普通页面优先使用 Android 原生界面；只有未接通原生接口的功能才需手动打开网站授权。", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = ::openAvenqirTools,
                        modifier = Modifier.fillMaxWidth()) {
                        Text("AVENQIR 网址与工具中心 · 浏览器标签页")
                    }
                    AdminDestination.entries.forEach { entry ->
                        val nativeSection = when (entry) {
                            AdminDestination.PUBLIC_MAIL -> MailSection.INBOX
                            AdminDestination.TRANSFER -> MailSection.TRANSFER
                            AdminDestination.OVERVIEW, AdminDestination.MAIL -> MailSection.ADMIN
                            else -> null
                        }
                        OutlinedButton(
                            onClick = {
                                if (nativeSection != null) openSection(nativeSection)
                                else navigateTo(entry.address)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(entry.title + if (nativeSection == null) " · 网站授权" else "") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTools = false }) { Text("关闭") }
            }
        )
    }

    @Composable
    private fun NativeTransferContent() {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("文件", style = MaterialTheme.typography.headlineMedium)
            Text("原生文件中心", style = MaterialTheme.typography.titleMedium)
            if(workspace==MailWorkspace.ORDINARY && nativeDeviceClient.isBound()) {
                NativeTransferAccountCard(nativeDeviceClient,stillAuthorized={unlocked && workspace==MailWorkspace.ORDINARY && activeSection==MailSection.TRANSFER},onUnauthorized={rejectNativeReadAuthorization()},transferBusy=transferBusy)
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_file), contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text("文件传输", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "选择文件后主动确认加密上传。文件名和正文均在本机加密，服务器只接收密文。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        enabled=!transferBusy,onClick = { launchNativeDocumentPicker(false) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("从手机选择文件") }
                    if(workspace==MailWorkspace.ORDINARY&&nativeDeviceClient.isBound()){
                        var confirmDiscard by androidx.compose.runtime.remember(nativeDeviceClient.currentId()){mutableStateOf(false)}
                        Text("网络中断或重启后，可继续上传或恢复已就绪的分享链接。保存链接后清理暂存，才可开始新的上传。",style=MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            OutlinedButton(enabled=!transferBusy&&transferFilename.isBlank(),onClick=::resumeNativeUpload,modifier=Modifier.weight(1f)){Text("继续 / 恢复链接")}
                            TextButton(enabled=!transferBusy&&transferFilename.isBlank(),onClick={confirmDiscard=true},modifier=Modifier.weight(1f)){Text("清理暂存")}
                        }
                        if(confirmDiscard&&!transferBusy)AlertDialog(onDismissRequest={confirmDiscard=false},title={Text("清理本机加密暂存？")},
                            text={Text("先保存已就绪的完整分享链接。此操作仅删除本机恢复材料（包括旧设备暂存）；不会删除服务器文件或退还额度。清理后不能继续上传或找回原链接。")},
                            confirmButton={TextButton(onClick={confirmDiscard=false;discardNativeUploadCheckpoint()}){Text("确认清理")}},
                            dismissButton={TextButton(onClick={confirmDiscard=false}){Text("取消")}})
                    }
                    if(transferBusy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(transferNotice.isNotBlank())Text("操作反馈："+transferNotice,style=MaterialTheme.typography.bodyMedium)
                    if(transferShare.isNotBlank()){
                        Text("服务器已确认加密分享就绪。请保存完整链接；链接内含解密密钥。",style=MaterialTheme.typography.bodySmall)
                        Button(onClick={if(SensitiveMailClipboard.copy(this@MainActivity,ClipData.newPlainText("Orbit 加密分享",transferShare)))transferNotice="已复制加密分享链接（敏感剪贴板）。"},modifier=Modifier.fillMaxWidth()){Text("复制完整分享链接")}
                    }
                    if (nativePickedFiles.isNotEmpty()) {
                        Text("本机已选择 ${nativePickedFiles.size} 个文件（仅选取不等于已上传）",
                            style = MaterialTheme.typography.titleSmall)
                        nativePickedFiles.forEach { file ->
                            Text(file.displayName +
                                (if(file.sizeBytes >= 0) " · ${file.sizeBytes} B" else " · 大小未知"),
                                style=MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(enabled=!transferBusy,onClick={nativePickedFiles = emptyList()}) {
                            Text("清空本机选择")
                        }
                        if(workspace==MailWorkspace.ORDINARY&&nativeDeviceClient.isBound()) NativeTransferUploadConfirm(enabled=!transferBusy&&transferFilename.isBlank(),files=nativePickedFiles,onConfirm=::uploadNativeTransfer)
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("接收加密文件", style = MaterialTheme.typography.titleMedium)
                    Text("兼容官方 v2 单文件与 v3 多文件分享，最多100 MiB。多文件保存为 ZIP。完整下载密文加密暂存，10分钟内可恢复；过期后需清理。恢复须重新输入原链接。",style=MaterialTheme.typography.bodySmall)
                    var clearReceive by androidx.compose.runtime.remember{mutableStateOf(false)}
                    TextButton(enabled=!transferBusy&&transferFilename.isBlank(),onClick={clearReceive=true}){Text("清理下载暂存")}
                    if(clearReceive&&!transferBusy)AlertDialog(onDismissRequest={clearReceive=false},title={Text("清理下载恢复材料？")},
                        text={Text("只删除本机加密暂存，不退还下载次数。若已计次但尚未保存，清理后可能无法再次下载。")},
                        confirmButton={TextButton(onClick={clearReceive=false;clearReceiveCheckpoint()}){Text("确认清理")}},
                        dismissButton={TextButton(onClick={clearReceive=false}){Text("取消")}})
                    OutlinedTextField(value=transferLink,onValueChange={transferLink=it.take(512)},
                        enabled=!transferBusy&&transferFilename.isEmpty(),label={Text("粘贴完整分享链接")},
                        visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
                    if(transferFilename.isBlank())Button(enabled=!transferBusy&&transferLink.isNotBlank(),onClick=::prepareTransferReceive,modifier=Modifier.fillMaxWidth()){Text("验证分享链接")}
                    else {
                        Text(transferFilename,maxLines=2,style=MaterialTheme.typography.titleSmall)
                        Text("${transferSize} B",style=MaterialTheme.typography.labelSmall)
                        Button(enabled=!transferBusy,onClick=::chooseTransferDestination,modifier=Modifier.fillMaxWidth()){Text("确认下载并保存")}
                        Text("确认服务端下载计次后才写入文件。若写入失败，保留完整密文与原租约；重新保存不会创建新租约。",style=MaterialTheme.typography.labelSmall)
                    }
                    if(transferBusy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(transferNotice.isNotBlank())Text(transferNotice,style=MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick={invalidateTransferReceive()},enabled=transferBusy||transferFilename.isNotBlank()){Text("取消传输")}
                    Text("单文件直接保存，多文件保存为 ZIP；上传需已验证普通账号及独立身份复核。",style=MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled=!transferBusy,onClick={
                        try { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://inbox.kango99w.de/transfer/"))) }
                        catch(_:Exception){transferNotice="无法打开官方文件传输网页。"}
                    },modifier=Modifier.fillMaxWidth()){Text("在官方网页上传或接收多文件")}
                }
            }
        }
    }

    private fun connectPrivateMail() {
        if (!unlocked || privateMailBusy || !adminAuthenticated) {
            privateMailError = "请先在管理员页完成独立管理员登录与 2FA。"
            return
        }
        val generation = privateMailGeneration.incrementAndGet()
        val nativeEpoch = privateMailClient.epoch()
        val adminEpoch = nativeAdminClient.requestEpoch()
        val expectedOwner = adminUsername
        privateDraftOwner = null
        privateMailBusy = true
        privateMailError = ""
        privateMailNotice = ""
        privateMailIo.execute {
            val status = nativeAdminClient.get("/api/admin/status",adminEpoch)
            val verifiedOwner = status.value?.optString("username")?.takeIf {
                status.status == 200 && status.value?.optBoolean("authenticated") == true &&
                    it == expectedOwner && PrivateMailDraftStore.validOwner(it)
            }
            val handoff = nativeAdminClient.post("/api/admin/private-mail-handoff",
                JSONObject(), adminEpoch)
            val token = if (handoff.status == 200)
                NativePrivateMailClient.extractHandoffToken(
                    handoff.value?.optString("handoff_url")) else null
            val connection = if (token != null)
                privateMailClient.handoff(token, nativeEpoch)
            else NativePrivateMailClient.Reply(handoff.status,null,
                handoff.error ?: "PRIVATE_HANDOFF_DENIED")
            runOnUiThread {
                if (!unlocked || workspace != MailWorkspace.ADMIN ||
                    privateMailGeneration.get() != generation)
                    return@runOnUiThread
                privateMailBusy = false
                val ok = connection.status == 200 &&
                    connection.value?.optBoolean("ok") == true &&
                    privateMailClient.hasLocalSession()
                privateMailReady = ok
                if (ok) {
                    privateDraftOwner=verifiedOwner?.takeIf { adminAuthenticated && adminUsername == it }
                    privateMailNotice = "已建立私人发信会话（8 小时）；不使用普通账号权限。"
                } else {
                    privateMailError = "私人发信授权失败：管理员 HTTP ${handoff.status}；" +
                        "私人发信 HTTP ${connection.status} · " +
                        (connection.error ?: "UNKNOWN")
                }
            }
        }
    }

    private fun privateAttachmentPayload(files: List<NativeSelectedFile>): JSONArray {
        require(files.size <= 3) { "附件最多 3 个" }
        val items = JSONArray()
        var total = 0L
        files.forEach { file ->
            val stream = contentResolver.openInputStream(file.uri)
                ?: throw IllegalArgumentException("无法打开附件")
            val data = ByteArrayOutputStream()
            stream.use { input ->
                val chunk = ByteArray(16_384)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    total += n
                    if (total > 5L * 1024 * 1024)
                        throw IllegalArgumentException("附件总大小不能超过 5 MiB")
                    data.write(chunk,0,n)
                }
            }
            items.put(JSONObject()
                .put("filename", file.displayName.replace('/', '_')
                    .replace('\\', '_').take(120))
                .put("content", Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP))
                .put("content_type", contentResolver.getType(file.uri)
                    ?: "application/octet-stream"))
        }
        return items
    }

    /** Only an explicitly selected, verified administrator message may seed the
     * independent private sender. Never overwrite a live draft or retry ID. */
    private fun openPrivateQuickCompose(seed:PrivateMailSeed,owner:String) {
        if(privateDraftScope()!=owner || privateMailBusy || activeSection!=MailSection.ADMIN ||
            adminSelectedMessage==null || adminSelectedMessageId!=adminSelectedMessage?.id)return
        if(privateDraftAttempted || privateDraftLinked || privateMailFiles.isNotEmpty() ||
            listOf(privateMailTo,privateMailCc,privateMailBcc,privateMailSubject,privateMailText,privateMailScheduledAt).any{it.isNotBlank()}) {
            message="写信页已有内容或未确认发送，请先处理原邮件。"
            return
        }
        clearPrivateCompose()
        privateMailTo=seed.to
        privateMailSubject=seed.subject
        privateMailText=seed.body
        privateMailNotice="已预填新邮件；请确认发件身份、收件人和内容。未自动发送。"
        openSection(MailSection.PRIVATE)
    }

    private fun sendNativePrivateMail() {
        if (!unlocked || privateMailBusy || !privateMailReady) return
        if (privateMailFrom !in NativePrivateMailClient.SENDERS ||
            !NativePrivateMailClient.validEmailList(privateMailTo,true) ||
            !NativePrivateMailClient.validEmailList(privateMailCc) ||
            !NativePrivateMailClient.validEmailList(privateMailBcc) ||
            privateMailSubject.isBlank() || privateMailSubject.length > 200 ||
            privateMailText.isBlank() || privateMailText.length > 20_000) {
            privateMailError = "请核实发件身份、收件人、主题和正文。"
            return
        }
        val schedule = privateMailScheduledAt.trim()
        if (schedule.isNotBlank()) {
            val sendAt = try { java.time.Instant.parse(schedule).toEpochMilli() }
                catch (_:Exception) { 0L }
            val now = System.currentTimeMillis()
            if (sendAt < now + 60_000 || sendAt > now + 30L*24*60*60*1000 ||
                privateMailFiles.isNotEmpty()) {
                privateMailError = "定时发送需输入未来 1 分钟到 30 天内的 UTC ISO 时间；不能同时附加文件。"
                return
            }
        }
        val epoch = privateMailClient.epoch()
        val generation = privateMailGeneration.incrementAndGet()
        val sender = privateMailFrom
        val to = privateMailTo
        val cc = privateMailCc
        val bcc = privateMailBcc
        val subject = privateMailSubject.trim()
        val body = privateMailText
        val requestId = privateMailRequestId
        val files = privateMailFiles.toList()
        val linkedDraft = privateDraftLinked
        val draftEpoch = privateDraftStore.epoch()
        val draftOwner = privateDraftScope()
        val sentEpoch=privateSentStore.epoch()
        if (linkedDraft && draftOwner == null) {
            privateMailError = "请重新核验草稿所属管理员身份，再发送。"
            return
        }
        privateDraftAttempted = true
        privateMailBusy = true
        privateMailError = ""
        privateMailNotice = ""
        privateMailIo.execute {
            var error: String? = null
            var response: NativePrivateMailClient.Reply? = null
            var receiptSaved=false
            try {
                // Remove the submitted draft first: a timeout or killed process must
                // not offer an old draft as a new unsent message.
                if (linkedDraft && (draftOwner == null || !privateDraftStore.delete(draftOwner,draftEpoch)))
                    throw IllegalStateException("无法删除待提交草稿，已停止发送。")
                val json = JSONObject().put("from",sender)
                    .put("to",to).put("cc",cc).put("bcc",bcc)
                    .put("subject",subject).put("text",body)
                    .put("request_id",requestId)
                if (schedule.isNotBlank()) json.put("scheduled_at",schedule)
                if (files.isNotEmpty()) json.put("attachments",privateAttachmentPayload(files))
                response = privateMailClient.sendMessage(json, epoch)
                val receipt=PrivateSentReceipt.accepted(response.status,response.value,sender,to,subject,schedule,System.currentTimeMillis())
                if(receipt!=null && draftOwner!=null)receiptSaved=privateSentStore.append(draftOwner,sentEpoch,receipt)
            } catch (e: Exception) {
                error = e.message?.take(160) ?: "附件读取失败"
            }
            runOnUiThread {
                if (!unlocked || privateMailGeneration.get() != generation)
                    return@runOnUiThread
                privateMailBusy = false
                if (response?.status == 200 && response.value?.optBoolean("ok") == true) {
                    privateMailLastScheduledId = if (schedule.isNotBlank())
                        response.value?.optString("id").orEmpty() else ""
                    privateMailNotice = if (schedule.isNotBlank())
                        "服务器已接受定时邮件 · ID: ${privateMailLastScheduledId}"
                        else "发信服务已接受邮件 · ID: " +
                            response.value?.optString("id").orEmpty()
                    if(!receiptSaved)privateMailNotice+="；本机提交记录未保存。"
                    privateMailTo = ""
                    privateMailCc = ""
                    privateMailBcc = ""
                    privateMailSubject = ""
                    privateMailText = ""
                    privateMailScheduledAt = ""
                    privateMailFiles = emptyList()
                    privateMailRequestId = UUID.randomUUID().toString()
                    privateDraftLinked = false
                    privateDraftAttempted = false
                } else {
                    if (response?.status == 401) {
                        privateMailReady = false
                        privateDraftOwner = null
                    }
                    // Keep the same idempotency request ID after ambiguous
                    // upstream timeouts to prevent accidental duplicate sends.
                    privateMailError = error ?: "发送未获服务器成功确认：HTTP " +
                        (response?.status ?: "UNKNOWN") + " · " +
                        (response?.error ?: "UNKNOWN")
                }
            }
        }
    }

    private fun cancelNativePrivateScheduled() = cancelPrivateScheduledById(privateMailLastScheduledId)

    private fun cancelPrivateScheduledById(id:String) {
        if (!unlocked || !privateMailReady || privateMailBusy ||
            !PrivateSentReceipt.validId(id)) return
        val owner=privateDraftScope()
        val sentEpoch=privateSentStore.epoch()
        val generation = privateMailGeneration.incrementAndGet()
        val epoch = privateMailClient.epoch()
        privateMailBusy = true
        privateMailIo.execute {
            val response = privateMailClient.cancelScheduled(id,epoch)
            val accepted=response.status==200&&response.value?.opt("ok")==true
            val saved=accepted&&owner!=null&&privateSentStore.canceled(owner,sentEpoch,id)
            runOnUiThread {
                if (!unlocked || generation != privateMailGeneration.get())
                    return@runOnUiThread
                privateMailBusy = false
                if (response.status == 200 && response.value?.optBoolean("ok") == true) {
                    if(privateMailLastScheduledId==id)privateMailLastScheduledId=""
                    privateMailNotice="定时发信已被服务器确认取消。"+if(saved)"" else "本机记录未确认更新。"
                } else privateMailError="取消失败：HTTP ${response.status}，原任务状态未更改。"
            }
        }
    }

    @Composable
    private fun NativePrivateMailContent(openCalendar: () -> Unit) {
        val contactOwner = privateDraftScope()
        val recipientValid = NativePrivateMailClient.validEmailList(privateMailTo, true)
        val copyValid = NativePrivateMailClient.validEmailList(privateMailCc) && NativePrivateMailClient.validEmailList(privateMailBcc)
        val scheduleError = PrivateComposePresentation.scheduleError(
            privateMailScheduledAt, privateMailFiles.isNotEmpty(), System.currentTimeMillis())
        val canSubmit = !privateMailBusy && privateMailReady && recipientValid && copyValid &&
            privateMailSubject.isNotBlank() && privateMailText.isNotBlank() && scheduleError == null
        var confirmSend by remember(contactOwner, privateMailReady, privateMailRequestId, privateMailClient.epoch()) { mutableStateOf(false) }
        OrbitComposerFrame(
            footer = if (privateMailReady) {{
                OrbitSendBar(canSubmit, privateMailBusy, privateMailScheduledAt.isNotBlank()) { confirmSend = true }
            }} else null
        ) {
            Row(modifier=Modifier.fillMaxWidth(),
                verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    if (!privateMailReady) Text("新邮件",style=MaterialTheme.typography.titleLarge)
                    Text(if (privateMailReady) "私人发信 · 外部投递" else "需要独立发信授权",
                        style=MaterialTheme.typography.labelMedium, color=MaterialTheme.colorScheme.primary)
                }
                if(privateMailReady) TextButton(enabled=!privateMailBusy,onClick={
                    privateMailClient.clearLocalSession()
                    resetPrivateDraftIdentity()
                    clearPrivateCompose()
                    privateMailReady=false
                    privateMailNotice="已退出私人发信会话。"
                    privateMailError=""
                }) { Text("退出发信") }
            }
            if (privateMailError.isNotBlank())
                Text(privateMailError,color=MaterialTheme.colorScheme.error,
                    style=MaterialTheme.typography.bodySmall)
            if (privateMailNotice.isNotBlank())
                Text(privateMailNotice,color=MaterialTheme.colorScheme.primary,
                    style=MaterialTheme.typography.bodySmall)
            if (!privateMailReady) {
                Card(modifier=Modifier.fillMaxWidth()) {
                    Column(modifier=Modifier.padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("连接私人发信",style=MaterialTheme.typography.titleLarge)
                        Text("利用已通过 2FA 的管理员会话申请一次性交接令牌，" +
                            "再建立 mail.kango99w.de 的独立 8 小时发信会话。" +
                            "无需重新输入管理员密码或打开网站。",
                            style=MaterialTheme.typography.bodySmall)
                        Button(
                            enabled=adminAuthenticated && !privateMailBusy,
                            onClick=::connectPrivateMail,
                            modifier=Modifier.fillMaxWidth()
                        ) { Text(if(privateMailBusy) "正在验证…" else "连接私人发信") }
                        if(!adminAuthenticated)
                            OutlinedButton(
                                onClick={openSection(MailSection.ADMIN)},
                                modifier=Modifier.fillMaxWidth()
                            ) { Text("先完成管理员登录 / 2FA") }
                    }
                }
            } else {
                var draftExpanded by remember(contactOwner){mutableStateOf(false)}
                if(contactOwner==null) OutlinedButton(enabled=!privateMailBusy && adminAuthenticated,onClick=::connectPrivateMail,modifier=Modifier.fillMaxWidth()){Text("核验发信身份以启用额度及联系人")}
                var showContacts by androidx.compose.runtime.remember(contactOwner) { mutableStateOf(false) }
                var contactTarget by androidx.compose.runtime.remember(contactOwner) { mutableStateOf("to") }
                var showSent by androidx.compose.runtime.remember(contactOwner) { mutableStateOf(false) }
                if(contactOwner!=null) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        val inset = androidx.compose.foundation.layout.PaddingValues(horizontal=4.dp)
                        OutlinedButton(enabled=!privateMailBusy,onClick={showSent=true},contentPadding=inset,modifier=Modifier.weight(1f)){Text("发信回执")}
                        OutlinedButton(enabled=!privateMailBusy,onClick={draftExpanded=true},contentPadding=inset,modifier=Modifier.weight(1f)){Text("本机草稿")}
                        // An optional shortcut to the same top-level destination.
                        OutlinedButton(enabled=!privateMailBusy,onClick=openCalendar,contentPadding=inset,modifier=Modifier.weight(.75f)){Text("日历")}
                    }
                    if(showSent)PrivateSentDialog(contactOwner,privateSentStore,
                        stillAuthorized={privateDraftScope()==contactOwner&&activeSection==MailSection.PRIVATE},onDismiss={showSent=false},
                        onCancel={id->showSent=false;if(privateDraftScope()==contactOwner)cancelPrivateScheduledById(id)})
                    if(draftExpanded) AlertDialog(onDismissRequest={draftExpanded=false},title={Text("本地加密草稿")},
                        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                            Text("仅保存一份非空文字草稿，不保存附件或授权凭据。恢复将替换当前输入；发送结果不确定时禁止保存或恢复。",style=MaterialTheme.typography.bodySmall)
                            OutlinedButton(enabled=!privateMailBusy&&!privateDraftAttempted,onClick={draftExpanded=false;privateDraftConfirm="save"},modifier=Modifier.fillMaxWidth()){Text("保存当前草稿")}
                            OutlinedButton(enabled=!privateMailBusy&&!privateDraftAttempted,onClick={draftExpanded=false;privateDraftConfirm="load"},modifier=Modifier.fillMaxWidth()){Text("恢复已有草稿")}
                            TextButton(enabled=!privateMailBusy,onClick={draftExpanded=false;privateDraftConfirm="delete"}){Text("删除本地草稿",color=MaterialTheme.colorScheme.error)}
                        }},confirmButton={TextButton(onClick={draftExpanded=false}){Text("关闭")}})
                    if(showContacts) PrivateContactsDialog(owner=contactOwner,store=privateContactsStore,
                        stillAuthorized={privateDraftScope()==contactOwner},
                        onDismiss={showContacts=false},onPick={email->
                            if(privateDraftScope()==contactOwner && !privateMailBusy) {
                                val current=when(contactTarget){"cc"->privateMailCc;"bcc"->privateMailBcc;else->privateMailTo}
                                val updated=PrivateContactPolicy.append(current,email,if(contactTarget=="to")1200 else 1000)
                                if(updated!=null)when(contactTarget){"cc"->privateMailCc=updated;"bcc"->privateMailBcc=updated;else->privateMailTo=updated}
                                else privateMailError="地址格式、人数或长度超出限制；原内容已保留。"
                                showContacts=false
                            }
                        })
                }
                val attachmentSummary=PrivateComposePresentation.attachments(privateMailFiles.map{it.sizeBytes})
                Box(modifier=Modifier.fillMaxWidth()) {
                    OutlinedButton(enabled=!privateMailBusy,
                        onClick={privateMailSenderDropdown=true},
                        modifier=Modifier.fillMaxWidth()) {
                        Text("发件人  " + privateMailFrom,modifier=Modifier.weight(1f))
                        Text("⌄")
                    }
                    DropdownMenu(expanded=privateMailSenderDropdown,
                        onDismissRequest={privateMailSenderDropdown=false},
                        modifier=Modifier.fillMaxWidth()) {
                        NativePrivateMailClient.SENDERS.forEach { sender ->
                            DropdownMenuItem(text={Text(sender)},onClick={
                                privateMailFrom=sender
                                privateMailSenderDropdown=false
                            })
                        }
                    }
                }
                OutlinedTextField(value=privateMailTo,
                    enabled=!privateMailBusy,
                    onValueChange={privateMailTo=it.take(1200)},
                    label={Text("收件人")},
                    supportingText={Text(if(privateMailTo.isNotBlank()&&!recipientValid)"请检查邮箱地址（最多20个）" else "多个地址用逗号、分号或换行分隔")},
                    isError=privateMailTo.isNotBlank()&&!recipientValid,
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email,autoCorrectEnabled=false),
                    singleLine=false,maxLines=3,modifier=Modifier.fillMaxWidth())
                if(contactOwner!=null && !showContacts) PrivateContactSuggestions(contactOwner,privateContactsStore,
                    privateMailTo,enabled=!privateMailBusy,stillAuthorized={privateDraftScope()==contactOwner},
                    onSelect={address->if(privateDraftScope()==contactOwner && !privateMailBusy){
                        PrivateContactPolicy.complete(privateMailTo,address)?.let{privateMailTo=it}
                    }})
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled=!privateMailBusy && contactOwner!=null,onClick={contactTarget="to";showContacts=true}) { Text("联系人") }
                    TextButton(onClick={privateMailExpandCc=!privateMailExpandCc}) {
                        Text(if(privateMailExpandCc) "收起抄送 / 密送" else "抄送 / 密送 · "+(PrivateComposePresentation.recipientCount(privateMailCc)+PrivateComposePresentation.recipientCount(privateMailBcc)))
                    }
                }
                if(privateMailExpandCc) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                        TextButton(enabled=!privateMailBusy&&contactOwner!=null,onClick={contactTarget="cc";showContacts=true}){Text("＋ 抄送联系人")}
                    }
                    OutlinedTextField(value=privateMailCc,
                    enabled=!privateMailBusy,
                        onValueChange={privateMailCc=it.take(1000)},
                        label={Text("CC 抄送")},
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email,autoCorrectEnabled=false),
                        isError=!NativePrivateMailClient.validEmailList(privateMailCc),modifier=Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                        TextButton(enabled=!privateMailBusy&&contactOwner!=null,onClick={contactTarget="bcc";showContacts=true}){Text("＋ 密送联系人")}
                    }
                    OutlinedTextField(value=privateMailBcc,
                    enabled=!privateMailBusy,
                        onValueChange={privateMailBcc=it.take(1000)},
                        label={Text("BCC 密送")},
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email,autoCorrectEnabled=false),
                        isError=!NativePrivateMailClient.validEmailList(privateMailBcc),modifier=Modifier.fillMaxWidth())
                }
                OrbitComposeFields(
                    privateMailSubject, privateMailText, enabled = !privateMailBusy,
                    onSubject = { privateMailSubject = it }, onBody = { privateMailText = it },
                    bodyLabel = "邮件正文", bodyLimit = 20_000
                )
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    OutlinedButton(enabled=!privateMailBusy,
                        onClick={launchNativeDocumentPicker(true)}) {
                        Text("添加附件")
                    }
                    Text(attachmentSummary,style=MaterialTheme.typography.labelSmall,modifier=Modifier.weight(1f))
                }
                privateMailFiles.forEach { file ->
                    Row(modifier=Modifier.fillMaxWidth(),
                        horizontalArrangement=Arrangement.SpaceBetween,
                        verticalAlignment=Alignment.CenterVertically) {
                        Text(file.displayName,style=MaterialTheme.typography.bodySmall,
                            modifier=Modifier.weight(1f),maxLines=1)
                        TextButton(enabled=!privateMailBusy,
                            onClick={privateMailFiles=
                                privateMailFiles.filterNot { it.uri == file.uri }}) {
                            Text("移除")
                        }
                    }
                }
                var scheduleExpanded by androidx.compose.runtime.remember { mutableStateOf(false) }
                OrbitSectionHeader("定时发送（可选）",scheduleExpanded,{scheduleExpanded=!scheduleExpanded},subtitle=if(privateMailScheduledAt.isBlank())"未设置" else runCatching{java.time.Instant.parse(privateMailScheduledAt).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm z"))}.getOrDefault("时间格式待核验"))
                if(scheduleExpanded){
                    val zone=java.time.ZoneId.systemDefault()
                    val localScheduled=runCatching{java.time.Instant.parse(privateMailScheduledAt).atZone(zone)}.getOrNull()
                    if(localScheduled!=null)Text("本地时间："+localScheduled.format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm z")),style=MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        OutlinedButton(enabled=!privateMailBusy&&privateMailFiles.isEmpty()&&contactOwner!=null,onClick={
                            val epoch=privateMailClient.epoch()
                            val now=java.time.ZonedDateTime.now(zone).plusMinutes(5)
                            val initial=localScheduled?.takeIf{it.isAfter(now)}?:now
                            fun validOwner()=unlocked&&workspace==MailWorkspace.ADMIN&&activeSection==MailSection.PRIVATE&&privateMailReady&&!privateMailBusy&&privateDraftScope()==contactOwner&&privateMailClient.epoch()==epoch
                            android.app.DatePickerDialog(this@MainActivity,{_,year,month,day->
                                if(validOwner())android.app.TimePickerDialog(this@MainActivity,{_,hour,minute->
                                    if(validOwner()){
                                        val local=java.time.LocalDateTime.of(year,month+1,day,hour,minute)
                                        val offsets=zone.rules.getValidOffsets(local)
                                        if(offsets.size!=1)privateMailError="所选当地时间存在夏令时歧义或不存在，请选择其他时间或手动填写 UTC。"
                                        else{
                                            val candidate=local.toInstant(offsets.single()).toString()
                                            val error=PrivateComposePresentation.scheduleError(candidate,privateMailFiles.isNotEmpty(),System.currentTimeMillis())
                                            if(error==null){privateMailScheduledAt=candidate;privateMailError=""}else privateMailError=error
                                        }
                                    }
                                },initial.hour,initial.minute,true).show()
                            },initial.year,initial.monthValue-1,initial.dayOfMonth).apply{
                                datePicker.minDate=System.currentTimeMillis()
                                datePicker.maxDate=System.currentTimeMillis()+30L*24*60*60*1000
                            }.show()
                        },modifier=Modifier.weight(1f)){Text("选择日期与时间")}
                        TextButton(enabled=!privateMailBusy,onClick={privateMailScheduledAt="";scheduleExpanded=false}){Text("清除")}
                    }
                    OutlinedTextField(value=privateMailScheduledAt,enabled=!privateMailBusy,onValueChange={privateMailScheduledAt=it.take(40)},
                        label={Text("UTC 时间（高级）")},placeholder={Text("YYYY-MM-DDTHH:MM:SSZ")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    Text("最多提前 30 天；定时发送不能附加文件。",style=MaterialTheme.typography.labelSmall)
                }
                Text("失败保留正文；网络超时重试沿用同一请求 ID。",style=MaterialTheme.typography.labelSmall)
                if(scheduleError!=null)Text(scheduleError,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                if(confirmSend&&canSubmit) AlertDialog(
                    onDismissRequest={confirmSend=false},title={Text("确认发信？")},
                    text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text("发件人：$privateMailFrom")
                        Text("收件人 · ${PrivateComposePresentation.recipientCount(privateMailTo)} 个",style=MaterialTheme.typography.labelMedium)
                        Text(PrivateComposePresentation.recipientSummary(privateMailTo),style=MaterialTheme.typography.bodySmall)
                        if(privateMailCc.isNotBlank())Text("抄送：\n"+PrivateComposePresentation.recipientSummary(privateMailCc))
                        if(privateMailBcc.isNotBlank())Text("密送：\n"+PrivateComposePresentation.recipientSummary(privateMailBcc))
                        Text(privateMailSubject,style=MaterialTheme.typography.titleMedium,maxLines=3)
                        Text(attachmentSummary)
                        if(privateMailScheduledAt.isNotBlank())Text("定时（UTC）：$privateMailScheduledAt")
                    }},confirmButton={TextButton(enabled=canSubmit,onClick={confirmSend=false;if(canSubmit&&privateMailReady&&!privateMailBusy)sendNativePrivateMail()}){Text("确认提交")}},
                    dismissButton={TextButton(onClick={confirmSend=false}){Text("继续编辑")}})
                if(privateMailLastScheduledId.isNotBlank())
                    OutlinedButton(enabled=!privateMailBusy,
                        onClick=::cancelNativePrivateScheduled) {
                        Text("取消上次定时发送")
                    }
                var toolsExpanded by remember(contactOwner) { mutableStateOf(false) }
                HorizontalDivider()
                if (contactOwner != null) {
                    OrbitSectionHeader("发信额度", toolsExpanded, { toolsExpanded = !toolsExpanded })
                    if (toolsExpanded) PrivateQuotaCard(owner=contactOwner, refreshKey=privateMailRequestId,
                        client=privateMailClient, stillAuthorized={privateDraftScope()==contactOwner},
                        sendBusy=privateMailBusy)
                }
                if(privateDraftConfirm.isNotEmpty()) AlertDialog(
                    onDismissRequest={privateDraftConfirm=""},
                    title={Text("确认本地草稿操作？")},
                    text={Text(when(privateDraftConfirm) {
                        "save" -> "覆盖本管理员已保存的文字草稿。"
                        "load" -> "用本地草稿替换当前输入的文字与附件。"
                        else -> "删除本管理员已保存的加密草稿；不删除服务器邮件。"
                    })},
                    confirmButton={TextButton(onClick={
                        val action=privateDraftConfirm
                        privateDraftConfirm=""
                        privateDraftAction(action)
                    }) { Text("确认") }},
                    dismissButton={TextButton(onClick={privateDraftConfirm=""}) { Text("取消") }})
                Text("仅成功提交给发信服务才会显示已接受；最终送达仍以邮件服务商状态为准。",
                    style=MaterialTheme.typography.bodySmall)
            }
        }
    }

    /** Status verification must paint the authenticated screen immediately.
     * Mailbox and provider reads are independent and must not block login. */
    private fun refreshNativeAdmin() {
        if (!unlocked || adminBusy || adminPasskeyBusy || workspace!=MailWorkspace.ADMIN) return
        probeNativeAdminPasskeys()
        val generation = adminGeneration.incrementAndGet()
        val epoch = nativeAdminClient.requestEpoch()
        adminBusy = true
        adminMailboxListLoading = true
        adminError = ""
        adminIo.execute {
            val status = nativeAdminClient.get("/api/admin/status", epoch)
            val authorized = status.status == 200 &&
                status.value?.optBoolean("authenticated") == true
            runOnUiThread {
                if (!unlocked || workspace!=MailWorkspace.ADMIN ||
                    adminGeneration.get()!=generation) return@runOnUiThread
                adminBusy=false
                val loginWasJustAccepted=adminLoginVerificationPending
                adminLoginVerificationPending=false
                adminSessionUnknown=status.status!=200 || status.value==null
                val owner = privateDraftOwner
                if (owner != null && (!authorized || status.value?.optString("username") != owner)) {
                    privateMailGeneration.incrementAndGet()
                    privateMailClient.clearLocalSession()
                    privateMailBusy=false
                    privateMailReady=false
                    resetPrivateDraftIdentity()
                    clearPrivateCompose()
                }
                val authChanged=adminAuthenticated!=authorized
                adminAuthenticated=authorized
                if(authChanged)probeNativeAdminPasskeys(force=true)
                adminLastServerVerifiedAtMs = if (authorized)
                    SystemClock.elapsedRealtime() else 0L
                if (!authorized) adminFastResumeBackgroundAtMs = 0L
                if (authorized) {
                    adminTotpRequired=false
                    adminUsername=status.value?.optString("username")
                        .orEmpty().take(32)
                    // Never use a truncated or coerced display string as a local storage principal.
                    exactAgendaAdmin = status.value?.opt("username") == adminUsername
                    workspacePrefs.edit().putString("last_workspace","admin").apply()
                    adminError=""
                } else {
                    adminMailboxListLoading=false
                    adminActivationGeneration.incrementAndGet()
                    adminActivationTarget=null
                    adminActivationError=""
                    adminActivationNotice=""
        adminMutationNotice=""
                    adminMailboxes=emptyList()
                    adminSelectedMailbox=null
                    adminSelectedMessage=null
                    adminSelectedMessageId=null
                    adminMessages=emptyList()
                    if(status.status!=200 || status.value==null) {
                        adminError="当前无法核验管理员会话（HTTP "+status.status+
                            "）。这不是密码错误；请检查网络后重试。"
                    } else if(!adminTotpRequired) {
                        adminError=if(loginWasJustAccepted)
                            "服务器已接受密码/2FA，但新的管理员会话未通过确认。"+
                            "已停止进入管理界面，请点击重新核验；不要重复提交动态码。"
                        else "服务器确认当前没有有效管理员会话。请重新登录。"
                    }
                }
            }
            if(!authorized)return@execute
            // Independent mailboxes. Account verification is not blocked by
            // either list, even when mail service returns 503 / timeout.
            fun asyncGet(path:String)=CompletableFuture.supplyAsync(
                {nativeAdminClient.get(path,epoch)},adminReadIo)
            val privateFuture=asyncGet("/api/admin/pieterj-mail/mailboxes")
            val ordinaryFuture=asyncGet("/api/admin/ordinary-inbox/mailboxes")
            val domainFuture=asyncGet("/api/admin/ordinary-inbox/domains")
            val managedFuture=asyncGet("/api/admin/pieterj-mail/status")
            fun receive(future:CompletableFuture<NativeAdminClient.Reply>):NativeAdminClient.Reply? =
                try { future.get(22,TimeUnit.SECONDS) } catch (_:Exception) {null}
            val privateRows=receive(privateFuture)
            val ordinaryRows=receive(ordinaryFuture)
            val privateVerified = authorized && privateRows?.status == 200 &&
                privateRows.value?.optJSONArray("mailboxes") != null
            val ordinaryVerified = authorized && ordinaryRows?.status == 200 &&
                ordinaryRows.value?.optJSONArray("mailboxes") != null
            val valid=privateVerified && ordinaryVerified
            val mailboxes =
                (if(privateVerified) AdminNativeModels.mailboxes(privateRows?.value,true)
                    else emptyList()) +
                (if(ordinaryVerified) AdminNativeModels.mailboxes(ordinaryRows?.value,false)
                    else emptyList())
            runOnUiThread {
                if(!unlocked || workspace!=MailWorkspace.ADMIN ||
                    adminGeneration.get()!=generation || !adminAuthenticated)
                    return@runOnUiThread
                adminMailboxListLoading=false
                if(privateRows?.status==401 || ordinaryRows?.status==401) {
                    // A later 401 is a server rejection, not a slow-source warning.
                    adminAuthenticated=false
                    adminLastServerVerifiedAtMs = 0L
                    adminFastResumeBackgroundAtMs = 0L
                    adminMailboxes=emptyList()
                    adminMessages=emptyList()
                    adminSelectedMailbox=null
                    adminError="邮箱接口拒绝管理员会话（HTTP 401）；请重新核验。"
                    return@runOnUiThread
                }
                adminMailboxes = mailboxes
                if(valid)adminLastMailboxSyncMs=SystemClock.elapsedRealtime()
                if(!valid)adminError=
                    "部分邮箱来源读取失败：固定邮箱 HTTP "+
                    (privateRows?.status ?: 0)+"，临时邮箱 HTTP "+
                    (ordinaryRows?.status ?: 0)+
                    "。只显示本次已核验的邮箱；其他来源未核验不代表空邮箱。"
                val selected=adminSelectedMailbox
                val selectedScopeVerified=if(selected?.privateMailbox==true)
                    privateVerified else ordinaryVerified
                if(selected!=null && (!selectedScopeVerified ||
                    mailboxes.none { it.id==selected.id &&
                        it.privateMailbox==selected.privateMailbox })) {
                    adminSelectedMailbox=null
                    adminSelectedMessage=null
                    adminSelectedMessageId=null
                    adminMessages=emptyList()
                    adminMessagesLoaded=false
                    adminMessagesError="所选邮箱未在本次服务器核验中返回；请重新同步。"
                }
            }
            if(authorized) adminReadIo.execute {
                // Show verified mailbox list before optional domains.
                val domainRows=receive(domainFuture)
                val managedRows=receive(managedFuture)
                val privateOptions=if(managedRows?.status==200)
                    AdminDomainSelection.permanent(managedRows.value)
                    else emptyList()
                val ordinaryOptions=if(domainRows?.status==200)
                    AdminDomainSelection.temporary(domainRows.value)
                    else emptyList()
                runOnUiThread {
                    if(unlocked && adminAuthenticated &&
                        workspace==MailWorkspace.ADMIN &&
                        generation==adminGeneration.get()) {
                        if(managedRows?.status==200)
                            adminPrivateDomainOptions=privateOptions
                        if(domainRows?.status==200)
                            adminOrdinaryDomainOptions=ordinaryOptions
                    }
                }
            }
        }
    }

    /** Unverified capabilities remain disabled; offer a visible retry instead of hiding the feature. */
    private fun probeNativeAdminPasskeys(force:Boolean=false) {
        if(!unlocked || workspace!=MailWorkspace.ADMIN || adminPasskeyProbeBusy || adminPasskeyBusy) return
        val now=SystemClock.elapsedRealtime()
        if(!force && adminPasskeyProbeAtMs>0L && now-adminPasskeyProbeAtMs in 0..300_000L)
            return
        adminPasskeyProbeBusy=true
        adminPasskeyCapability=null
            adminPasskeyEnrollment=null
            adminPasskeyEnrollmentNotice="尚未核实服务器登记状态"
        adminPasskeyAvailability="正在核验通行密钥服务…"
        adminPasskeyProbeAtMs=now
        val token=adminPasskeyGeneration.get()
        val epoch=nativeAdminClient.requestEpoch()
        val checkEnrollment=adminAuthenticated
        adminReadIo.execute {
            val response=nativeAdminClient.get("/api/admin/passkeys/capabilities",epoch)
            val enrollmentReply=if(checkEnrollment)nativeAdminClient.get("/api/admin/passkeys/enrollment-status",epoch) else null
            val enrollment=if(enrollmentReply?.status==200)NativeAdminPasskeyGateway.Enrollment.parse(enrollmentReply.value) else null
            val capability=if(response.status==200 && nativeAdminPasskeys.matchesInstalledCertificate(response.value))
                NativeAdminPasskeyGateway.Capability.parse(
                    response.value,BuildConfig.APPLICATION_ID)
                else null
            runOnUiThread {
                if(unlocked && workspace==MailWorkspace.ADMIN &&
                    adminPasskeyGeneration.get()==token) {
                    adminPasskeyProbeBusy=false
                    if(epoch!=nativeAdminClient.requestEpoch()){
                        adminPasskeyProbeAtMs=0L
                        adminPasskeyCapability=null
            adminPasskeyEnrollment=null
            adminPasskeyEnrollmentNotice="尚未核实服务器登记状态"
                        adminPasskeyAvailability="管理员会话已变化，请重新核验通行密钥。"
                        return@runOnUiThread
                    }
                    if(checkEnrollment!=adminAuthenticated){
                        adminPasskeyProbeAtMs=0L
                        probeNativeAdminPasskeys(force=true)
                        return@runOnUiThread
                    }
                    adminPasskeyCapability=capability
                    if(checkEnrollment&&adminAuthenticated){
                        adminPasskeyEnrollment=enrollment
                        adminPasskeyEnrollmentNotice=when {
                            enrollment==null -> "无法核实服务器登记（HTTP "+(enrollmentReply?.status?:0)+"）"
                            !enrollment.totpReady -> "请先完成管理员 2FA"
                            enrollment.count==0 -> "服务器尚无已登记通行密钥"
                            else -> "服务器已登记 "+enrollment.count+" 个通行密钥"
                        }
                    }
                    adminPasskeyAvailability=when {
                        capability!=null -> "服务器能力及 APK 签名已核验；本机凭证需实际验证"
                        response.status!=200 -> "通行密钥服务暂不可用（HTTP ${response.status}）"
                        response.value?.optString("reason")=="PASSKEY_VERIFIER_NOT_READY" -> "服务端验证尚未启用；请使用密码及 2FA"
                        response.value?.opt("enabled")==true -> "当前 APK 签名或服务端关联协议未通过核验；请勿重新绑定或卸载原应用。"
                        else -> "服务端或应用签名关联尚未核验；请使用原登录方式"
                    }
                }
            }
        }
    }

    /** No private key or raw biometric data enters the APK or its cache.
     * Registration requires an authenticated admin session; sign-in does not. */
    private fun beginNativeAdminPasskey(registration:Boolean, reauth:JSONObject=JSONObject()) {
        val enabled=if(registration)adminPasskeyCapability?.registration==true
            else adminPasskeyCapability?.signIn==true
        if(!enabled || !unlocked || workspace!=MailWorkspace.ADMIN ||
            adminPasskeyProbeBusy || adminPasskeyBusy || adminBusy || adminSystemCredentialBusy ||
            activeSection!=MailSection.ADMIN || (registration!=adminAuthenticated)){
            reauth.remove("current_password");reauth.remove("current_totp")
            return
        }
        if(adminPasskeyProbeAtMs<=0L || SystemClock.elapsedRealtime()-adminPasskeyProbeAtMs !in 0..300_000L){
            reauth.remove("current_password");reauth.remove("current_totp")
            adminPasskeyNotice="通行密钥能力核验已过期，请重新检测后手动发起。"
            probeNativeAdminPasskeys(force=true)
            return
        }
        val generation=adminPasskeyGeneration.incrementAndGet()
        val epoch=nativeAdminClient.requestEpoch()
        val prefix=if(registration)"/api/admin/passkeys/registration"
            else "/api/admin/passkeys/authentication"
        adminPasskeyBusy=true
        adminPasskeyNotice=""
        adminReadIo.execute {
            val response=try { nativeAdminClient.post(prefix+"/options",reauth,epoch) }
                finally { reauth.remove("current_password"); reauth.remove("current_totp") }
            val challenge=if(response.status==200)
                NativeAdminPasskeyGateway.Challenge.parse(response.value,registration)
                else null
            runOnUiThread {
                if(!unlocked || workspace!=MailWorkspace.ADMIN ||
                    adminPasskeyGeneration.get()!=generation)return@runOnUiThread
                if(epoch!=nativeAdminClient.requestEpoch()){
                    adminPasskeyBusy=false
                    adminPasskeyNotice="管理员会话已变化，请重新发起通行密钥操作。"
                    return@runOnUiThread
                }
                if(challenge==null) {
                    adminPasskeyBusy=false
                    adminPasskeyNotice=NativeAdminPasskeyGateway.serverFeedback(response.status,response.value?.optString("error").orEmpty().ifBlank{response.error.orEmpty()})
                    probeNativeAdminPasskeys(force=true)
                    return@runOnUiThread
                }
                if(activeSection!=MailSection.ADMIN || (registration && adminPane!="security") ||
                    !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){
                    adminPasskeyBusy=false
                    adminPasskeyNotice="页面或前台状态已变化 [APP_NOT_RESUMED]；请手动重新发起。"
                    return@runOnUiThread
                }
                adminPasskeyNotice="正在打开系统凭证选择器…"
                adminPasskeySheetAtMs=SystemClock.elapsedRealtime()
                val callback:(JSONObject?,String?)->Unit={ credential,error ->
                    if(adminPasskeyGeneration.get()==generation)adminPasskeySheetAtMs=0L
                    if(!unlocked || workspace!=MailWorkspace.ADMIN ||
                        adminPasskeyGeneration.get()!=generation) {
                        // A superseded callback cannot mutate the next ceremony.
                    } else if(epoch!=nativeAdminClient.requestEpoch()){
                        adminPasskeyBusy=false
                        adminPasskeyNotice="管理员会话已变化，请重新发起通行密钥操作。"
                    } else if(credential==null) {
                        adminPasskeyBusy=false
                        if(!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)){
                            lock()
                            adminPasskeyNotice=error ?: "通行密钥未完成。"
                        } else {
                            adminPasskeyNotice=error ?: "通行密钥未完成。"
                            if(registration)probeNativeAdminPasskeys(force=true)
                        }
                    } else {
                        if(registration)adminPasskeyNotice="系统凭证已创建，正在等待服务器登记验证…"
                        adminReadIo.execute {
                            val verified=nativeAdminClient.post(
                                prefix+"/verify",credential,epoch)
                            runOnUiThread {
                                if(!unlocked || workspace!=MailWorkspace.ADMIN ||
                                    adminPasskeyGeneration.get()!=generation)
                                    return@runOnUiThread
                                adminPasskeyBusy=false
                                if(epoch!=nativeAdminClient.requestEpoch()){
                                    adminPasskeyNotice="管理员会话已变化，请重新核验。"
                                    probeNativeAdminPasskeys(force=true)
                                    return@runOnUiThread
                                }
                                if(registration) {
                                    adminPasskeyNotice=if(verified.status==201 &&
                                        verified.value?.optBoolean("registered")==true)
                                        "服务器已接受登记，正在重新核实有效凭证数量。"
                                    else NativeAdminPasskeyGateway.serverFeedback(verified.status,verified.value?.optString("error").orEmpty())
                                    probeNativeAdminPasskeys(force=true)
                                } else if(verified.status==200 &&
                                    verified.value?.optBoolean("authenticated")==true) {
                                    // Only a fresh /api/admin/status grants dashboard access.
                                    adminPasskeyNotice="通行密钥已通过服务器验证，正在确认管理员会话。"
                                    refreshNativeAdmin()
                                } else {
                                    adminPasskeyNotice=NativeAdminPasskeyGateway.serverFeedback(verified.status,verified.value?.optString("error").orEmpty())
                                }
                            }
                        }
                    }
                }
                if(registration) nativeAdminPasskeys.register(challenge,callback)
                else nativeAdminPasskeys.signIn(challenge,callback)
            }
        }
    }

    @Composable
    private fun NativePasskeyReauthDialog() {
        val action=adminPasskeyReauthAction
        var password by androidx.compose.runtime.remember(action) { mutableStateOf("") }
        var totp by androidx.compose.runtime.remember(action) { mutableStateOf("") }
        fun dismiss() { password="";totp="";adminPasskeyReauthAction="" }
        AlertDialog(onDismissRequest={dismiss()},
            title={Text(if(action=="revoke") "撤销所有通行密钥" else "安全登记通行密钥")},
            text={
                Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text(if(action=="revoke") "撤销后管理员会话将退出，需要重新登录。"
                        else "请再次输入管理员密码和当前动态码。二者只用于本次服务端校验，不保存。")
                    OutlinedTextField(value=password,onValueChange={password=it.take(128)},
                        label={Text("当前管理员密码")},singleLine=true,
                        visualTransformation=PasswordVisualTransformation())
                    OutlinedTextField(value=totp,onValueChange={totp=it.filter { ch->ch in '0'..'9' }.take(6)},
                        label={Text("当前 2FA 动态码")},singleLine=true)
                }
            },confirmButton={TextButton(enabled=password.isNotBlank()&&totp.length==6,onClick={
                val payload=JSONObject().put("current_password",password).put("current_totp",totp)
                dismiss()
                if(action=="register") beginNativeAdminPasskey(true,payload)
                else revokeNativeAdminPasskeys(payload)
            }) { Text("确认") }},
            dismissButton={TextButton(onClick={dismiss()}){Text("取消")}})
    }

    private fun revokeNativeAdminPasskeys(payload:JSONObject) {
        if(!unlocked || workspace!=MailWorkspace.ADMIN || !adminAuthenticated ||
            adminPasskeyCapability?.registration!=true || adminBusy || adminPasskeyBusy ||
            adminPasskeyProbeBusy || adminSystemCredentialBusy) {
            payload.remove("current_password");payload.remove("current_totp")
            return
        }
        val generation=adminPasskeyGeneration.incrementAndGet()
        val epoch=nativeAdminClient.requestEpoch()
        adminPasskeyBusy=true
        adminReadIo.execute {
            val response=try { nativeAdminClient.post("/api/admin/passkeys/revoke-all",payload,epoch) }
                finally { payload.remove("current_password");payload.remove("current_totp") }
            runOnUiThread {
                if(!unlocked || workspace!=MailWorkspace.ADMIN || adminPasskeyGeneration.get()!=generation)
                    return@runOnUiThread
                adminPasskeyBusy=false
                if(response.status==200 && response.value?.optBoolean("revoked")==true) {
                    lock()
                    message="所有通行密钥已撤销，请重新登录管理员账号。"
                } else adminPasskeyNotice="撤销未完成（HTTP ${response.status}）；请重新核验。"
            }
        }
    }

    /** Explicit user interaction only. Provider credentials remain in the OS vault. */
    private fun chooseAdminSystemCredential() {
        if(!unlocked || workspace!=MailWorkspace.ADMIN || adminBusy ||
            adminSystemCredentialBusy || adminPasskeyBusy || adminAuthenticated || adminTotpRequired)return
        adminSystemCredentialBusy=true
        adminCredentialNotice=""
        adminCredentialSheetStartedAtMs=SystemClock.elapsedRealtime()
        try {
            adminPasswordCredentials.choose { username,password,error ->
                adminSystemCredentialBusy=false
                adminCredentialSheetStartedAtMs=0L
                if(!unlocked || workspace!=MailWorkspace.ADMIN || adminAuthenticated ||
                    activeSection!=MailSection.ADMIN || adminTotpRequired)return@choose
                if(!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)){
                    lock()
                    adminCredentialNotice="系统凭据返回时应用已离开前台，请解锁后重新选择。"
                    return@choose
                }
                if(error!=null || username==null || password==null) {
                    adminCredentialNotice=error ?: "系统未提供有效登录凭据。"
                    return@choose
                }
                if(!username.matches(Regex("^[A-Za-z0-9_.-]{3,32}$")) ||
                    password.length !in 12..128) {
                    adminCredentialNotice="系统凭据不符合管理员账户格式，请核对保存的账号。"
                    return@choose
                }
                adminSignInUsername=username
                adminSignInPassword=password
                submitAdminNativeLogin()
            }
        } catch (_:Exception) {
            adminSystemCredentialBusy=false
            adminCredentialSheetStartedAtMs=0L
            adminCredentialNotice="当前系统无法启动密码凭据选择器。"+
                "请检查系统默认密码管理器是否启用，或先手动登录并保存密码。"
        }
    }

    private fun saveVerifiedAdminPasswordToSystem() {
        val pending=adminPasswordSavePending ?: return
        adminPasswordSavePending=null
        if(!unlocked || workspace!=MailWorkspace.ADMIN || !adminRememberSystemPassword)
            return
        adminSystemCredentialBusy=true
        adminCredentialSheetStartedAtMs=SystemClock.elapsedRealtime()
        try {
            adminPasswordCredentials.saveAfterVerifiedLogin(pending.first,pending.second) { saved,detail ->
                adminSystemCredentialBusy=false
                adminCredentialSheetStartedAtMs=0L
                if(unlocked && workspace==MailWorkspace.ADMIN)
                    adminCredentialNotice=if(saved)
                        "管理员密码已由系统凭据提供方保存；下次可选择凭据登录。"
                    else (detail ?: "未保存到系统凭据提供方；可使用原密码登录。")
            }
        } catch (_:Exception) {
            adminSystemCredentialBusy=false
            adminCredentialSheetStartedAtMs=0L
            adminCredentialNotice="系统密码管理器暂时无法启动；本机未保存你的密码。"
        }
    }

    /** Native first-party administrator username/password, followed by separate 2FA. */
    private fun submitAdminNativeLogin() {
        if (!unlocked || adminBusy || adminPasskeyBusy || adminSystemCredentialBusy ||
            workspace!=MailWorkspace.ADMIN || adminAuthenticated || adminTotpRequired) return
        val username = adminSignInUsername.trim()
        val password = adminSignInPassword
        if (!username.matches(Regex("^[A-Za-z0-9_.-]{3,32}$")) ||
            password.length !in 12..128) {
            adminError = "管理员用户名需为 3–32 位；密码至少 12 位。"
            return
        }
        adminPasswordSavePending=if(adminRememberSystemPassword) username to password else null
        val generation = adminGeneration.incrementAndGet()
        val requestEpoch = nativeAdminClient.requestEpoch()
        adminBusy = true
        adminError = ""
        adminIo.execute {
            val result = nativeAdminClient.post("/api/admin/login",
                JSONObject().put("username", username).put("password", password), requestEpoch)
            runOnUiThread {
                if (!unlocked || adminGeneration.get() != generation) return@runOnUiThread
                adminBusy = false
                adminSignInPassword = ""
                when {
                    result.status == 200 && result.value?.optBoolean("authenticated") == true -> {
                        adminTotpRequired = false
                        adminTotpCode = ""
                        adminLoginVerificationPending=true
                        refreshNativeAdmin()
                        saveVerifiedAdminPasswordToSystem()
                    }
                    result.status == 200 && result.value?.optBoolean("totp_required") == true -> {
                        adminTotpRequired = true
                        adminError = "管理员密码已验证，请输入管理员专用 2FA 动态码。"
                    }
                    else -> {
                        adminPasswordSavePending=null
                        adminError = "管理员登录未通过（HTTP ${result.status}；${result.error ?: "UNKNOWN"}）。"
                    }
                }
            }
        }
    }

    private fun submitAdminNativeTotp() {
        if (!unlocked || adminBusy || !adminTotpRequired) return
        val code = adminTotpCode.trim()
        if (!code.matches(Regex("^[0-9]{6}$"))) {
            adminError = "请输入当前 6 位管理员 2FA 动态码。"
            return
        }
        val generation = adminGeneration.incrementAndGet()
        val requestEpoch = nativeAdminClient.requestEpoch()
        adminBusy = true
        adminError = ""
        val wantsTrust=adminTrustThisDevice
        val trustDays=if(adminTrustDays==30)30 else 7
        adminIo.execute {
            val payload=JSONObject().put("code",code).put("trust_device",wantsTrust)
            if(wantsTrust)payload.put("device_label","Orbit Mail Android")
                .put("trust_days",trustDays)
            val result = nativeAdminClient.post("/api/admin/login/totp",
                payload, requestEpoch)
            runOnUiThread {
                if (!unlocked || adminGeneration.get() != generation) return@runOnUiThread
                adminBusy = false
                adminTotpCode = ""
                if (result.status == 200 &&
                    result.value?.optBoolean("authenticated") == true) {
                    adminTotpRequired = false
                    if(wantsTrust)adminCredentialNotice=
                        if(result.value?.optBoolean("trusted_device_created")==true)
                            "服务器已确认可信设备登记；有效期："+formatNativeMessageTime(result.value.optLong("trusted_device_expires_at"))+"。当前会话最长7天。"
                        else "已登录，但服务器未确认可信设备登记；继续使用普通会话。"
                    adminLoginVerificationPending=true
                    refreshNativeAdmin()
                    saveVerifiedAdminPasswordToSystem()
                } else {
                    adminError = "管理员 2FA 未通过（HTTP ${result.status}；${result.error ?: "UNKNOWN"}）。"
                    if (result.error == "ADMIN_TOTP_CHALLENGE_EXPIRED") {
                        adminTotpRequired = false
                        adminPasswordSavePending=null
                    }
                }
            }
        }
    }

    private fun openNativeAdminMailbox(mailbox: AdminNativeMailbox, searchMessageId: String? = null) {
        if (!unlocked || !adminAuthenticated || adminBusy ||
            !AdminNativeModels.validId(mailbox.id) || mailbox.status != "active") return
        val sameMailbox=adminSelectedMailbox?.id==mailbox.id &&
            adminSelectedMailbox?.privateMailbox==mailbox.privateMailbox
        adminSelectedMailbox = mailbox
        adminSelectedMessage = null
        adminSelectedMessageId = null
        adminDetailCache.clear()
        if(!sameMailbox) {
            adminSearchQuery=""
            adminMessages=emptyList()
        }
        adminMessagesLoaded=false
        adminMessagesError=if(sameMailbox)
            "正在重新同步；原有列表仅供参考，尚未验证新邮件。" else ""
        val generation = adminInboxReadGeneration.incrementAndGet()
        adminDetailReadGeneration.incrementAndGet()
        val requestEpoch = nativeAdminClient.requestEpoch()
        adminInboxLoading = true
        adminMessageLoading=false
        adminError = ""
        val path = if (mailbox.privateMailbox)
            "/api/admin/pieterj-mail/mailboxes/${mailbox.id}/messages"
        else "/api/admin/ordinary-inbox/mailboxes/${mailbox.id}/messages"
        adminReadIo.execute {
            val response = nativeAdminClient.get(path, requestEpoch)
            val usable=response.status==200 &&
                response.value?.optJSONArray("messages")!=null
            val rows = if(usable)AdminNativeModels.messages(response.value)
                else emptyList()
            runOnUiThread {
                if (!unlocked || !adminAuthenticated ||
                    workspace!=MailWorkspace.ADMIN ||
                    adminInboxReadGeneration.get()!=generation ||
                    adminSelectedMailbox?.id!=mailbox.id ||
                    adminSelectedMailbox?.privateMailbox!=mailbox.privateMailbox)
                    return@runOnUiThread
                adminInboxLoading = false
                if (response.status == 401) {
                    adminAuthenticated = false
                    adminMailboxes = emptyList()
                    adminSelectedMailbox = null
                } else if(usable) {
                    adminMessages=rows
                    adminMessagesLoaded=true
                    adminMessagesError=""
                    adminLastMessageSyncMs=SystemClock.elapsedRealtime()
                    if(searchMessageId!=null && activeSection==MailSection.ADMIN && adminPane=="mailboxes" && requestEpoch==nativeAdminClient.requestEpoch()) {
                        if(rows.any{it.id==searchMessageId})openNativeAdminMessage(searchMessageId)
                        else adminMessagesError="搜索命中的邮件不在本次已验证列表内；不会绕过读取校验。"
                    }
                } else {
                    adminMessagesLoaded=false
                    adminMessagesError="原生收件箱未同步成功（HTTP "+response.status+
                        if(response.status==200)"，服务器响应缺少 messages）。"
                        else "）。"+
                        "网站收到邮件不代表此接口已正确返回；请刷新并核对邮箱地址。"
                }
            }
        }
    }

    /** Only selected, authenticated administrator fixed-mailbox messages may be recategorized. */
    private fun changeAdminMailCategory(mailbox:AdminNativeMailbox,detail:AdminNativeDetail,category:String,onDone:(String)->Unit) {
        if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||activeSection!=MailSection.ADMIN||
            !mailbox.privateMailbox||adminSelectedMailbox?.id!=mailbox.id||adminSelectedMailbox?.privateMailbox!=true||
            adminSelectedMessage?.id!=detail.id||adminSelectedMessageId!=detail.id||adminBusy||
            !AdminNativeModels.validId(detail.id)||(category.isNotEmpty()&&category !in AdminNativeModels.categories))return
        val epoch=nativeAdminClient.requestEpoch()
        val generation=adminDetailReadGeneration.get()
        adminBusy=true
        adminReadIo.execute {
            val body=JSONObject().put("category_override",if(category.isEmpty()) JSONObject.NULL else category)
            val reply=nativeAdminClient.patch("/api/admin/pieterj-mail/messages/"+detail.id,body,epoch)
            val value=reply.value
            val actual=if(value?.isNull("category_override")==true)"" else value?.optString("category_override")
            val ok=reply.status==200&&value?.optBoolean("updated")==true&&value.optString("id")==detail.id&&
                value.has("category_override")&&actual==category
            runOnUiThread {
                if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||epoch!=nativeAdminClient.requestEpoch())return@runOnUiThread
                adminBusy=false
                if(reply.status==401){adminAuthenticated=false;adminDetailCache.clear();adminSelectedMessage=null;adminSelectedMessageId=null;adminError="管理员会话已过期";return@runOnUiThread}
                if(adminDetailReadGeneration.get()!=generation||adminSelectedMailbox?.id!=mailbox.id||adminSelectedMessageId!=detail.id)return@runOnUiThread
                if(ok) {
                    val updated=detail.copy(categoryOverride=category)
                    adminSelectedMessage=updated
                    adminDetailCache[adminDetailKey(mailbox,detail.id)]=SystemClock.elapsedRealtime() to updated
                    adminMessages=adminMessages.map{if(it.id==detail.id)it.copy(categoryOverride=category) else it}
                }
                onDone(if(ok)"服务器已确认分类" else "分类未保存（HTTP "+reply.status+"）")
            }
        }
    }

    private fun openNativeAdminMessage(id: String) {
        val mailbox = adminSelectedMailbox ?: return
        if (!unlocked || !adminAuthenticated || !adminMessagesLoaded || adminInboxLoading ||
            !AdminNativeModels.validId(id) ||
            adminMessages.none { it.id == id }) return
        val cacheKey=adminDetailKey(mailbox,id)
        val cached=adminDetailCache[cacheKey]
        val age=SystemClock.elapsedRealtime()-(cached?.first?:0L)
        if(cached!=null && age in 0..120_000L) {
            adminSelectedMessageId=id
            adminSelectedMessage=cached.second
            adminMessageLoading=false
            return
        }
        val generation = adminDetailReadGeneration.incrementAndGet()
        val requestEpoch = nativeAdminClient.requestEpoch()
        adminMessageLoading = true
        adminSelectedMessageId = id
        adminSelectedMessage = null
        adminError = ""
        val path = if (mailbox.privateMailbox) "/api/admin/pieterj-mail/messages/$id"
        else "/api/admin/ordinary-inbox/mailboxes/${mailbox.id}/messages/$id"
        adminReadIo.execute {
            val response = nativeAdminClient.get(path, requestEpoch)
            val detail = if (response.status == 200)
                AdminNativeModels.detail(response.value)?.takeIf { it.id == id } else null
            runOnUiThread {
                if (!unlocked || !adminAuthenticated ||
                    adminDetailReadGeneration.get()!=generation ||
                    adminSelectedMessageId != id ||
                    adminSelectedMailbox?.id != mailbox.id ||
                    adminSelectedMailbox?.privateMailbox != mailbox.privateMailbox)
                    return@runOnUiThread
                adminMessageLoading = false
                if (response.status == 401) {
                    adminAuthenticated = false
                    adminMailboxes = emptyList()
                    adminMessages = emptyList()
                    adminSelectedMailbox = null
                    adminSelectedMessageId = null
                } else if (detail != null) {
                    adminSelectedMessage = detail
                    adminDetailCache[cacheKey]=SystemClock.elapsedRealtime() to detail
                    if(adminDetailCache.size>12)
                        adminDetailCache.remove(adminDetailCache.keys.first())
                } else {
                    adminSelectedMessageId = null
                    adminDetailCache.remove(cacheKey)
                    adminError = "管理员邮件正文读取失败：HTTP ${response.status}"
                }
            }
        }
    }

    /** Verify recorded address ownership and enabled domains before offering
     * restore inside Create. Never construct authorization from the text field. */
    private fun openNativeAdminCreateDialog() {
        if(!unlocked || !adminAuthenticated || adminBusy ||
            workspace!=MailWorkspace.ADMIN)return
        showAdminCreateDialog=true
        adminCreateLookupRows=emptyList()
        adminCreateLookupAllowed=emptySet()
        adminCreateLookupReady=false
        adminCreateLookupBusy=true
        adminCreateLookupNotice=""
        val token=adminCreateLookupGeneration.incrementAndGet()
        val epoch=nativeAdminClient.requestEpoch()
        adminReadIo.execute {
            val recorded=nativeAdminClient.get("/api/admin/ordinary-inbox/recorded-addresses",epoch)
            val domains=nativeAdminClient.get("/api/admin/ordinary-inbox/domains",epoch)
            val ok=recorded.status==200 && domains.status==200 &&
                recorded.value?.optJSONArray("records")!=null &&
                domains.value?.optJSONArray("domains")!=null
            val rows=if(ok)AdminManagementModels.recordedAddresses(recorded.value)
                else emptyList()
            val allowed=if(ok)AdminDomainSelection.temporary(domains.value)
                .map { it.domain }.toSet() else emptySet()
            runOnUiThread {
                if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
                    !showAdminCreateDialog || token!=adminCreateLookupGeneration.get())
                    return@runOnUiThread
                adminCreateLookupBusy=false
                adminCreateLookupReady=ok
                adminCreateLookupRows=rows
                adminCreateLookupAllowed=allowed
                if(!ok)adminCreateLookupNotice=
                    "地址登记或域名校验失败。自定义临时邮箱暂不可创建，"+
                    "请关闭窗口后重试（HTTP "+recorded.status+"/"+domains.status+"）。"
            }
        }
    }

    private fun adminCreateExactAddress():String? {
        val local=adminCreateLocal.trim()
        val domain=adminCreateDomain.trim().lowercase(java.util.Locale.ROOT)
        val valid=if(adminCreatePrivate) AdminPrivatePrefixPolicy.valid(local)
            else local.matches(Regex("^[a-zA-Z0-9._-]{1,64}$"))
        if(local.isEmpty() || !valid || domain.isBlank())
            return null
        return (local+"@"+domain).lowercase(java.util.Locale.ROOT)
    }

    private fun adminCreateActivation():AdminMailboxActivationIntent? {
        if(adminCreatePrivate || !adminCreateLookupReady)return null
        val addr=adminCreateExactAddress()?:return null
        if(adminMailboxes.any { !it.privateMailbox &&
                it.address.equals(addr,ignoreCase=true) && it.status=="active" &&
                it.expiresAt>System.currentTimeMillis() })return null
        val registered=adminCreateLookupRows.firstOrNull {
            it.address.equals(addr,ignoreCase=true)
        }?.let {
            AdminMailboxActivationPolicy.forRecord(it,adminCreateLookupAllowed,adminMailboxes)
        }
        return registered ?: adminMailboxes.firstOrNull {
            !it.privateMailbox && it.address.equals(addr,ignoreCase=true)
        }?.let { AdminMailboxActivationPolicy.forMailbox(it,adminCreateLookupAllowed) }
    }

    private fun activateFromAdminCreate(intent:AdminMailboxActivationIntent) {
        if(!showAdminCreateDialog || adminCreatePrivate || !adminCreateLookupReady ||
            adminCreateActivation()!=intent)return
        adminCreateLookupGeneration.incrementAndGet()
        showAdminCreateDialog=false
        adminCreateDomainExpanded=false
        requestAdminMailboxActivation(intent)
    }

    private fun createNativeAdminMailbox() {
        if (!unlocked || !adminAuthenticated || adminBusy) return
        if(!adminCreatePrivate && adminCreateLocal.isNotBlank()) {
            if(!adminCreateLookupReady) {
                adminCreateLookupNotice="该自定义地址尚未完成登记核验，不允许盲目创建。"
                return
            }
            val action=adminCreateActivation()
            if(action!=null) {
                activateFromAdminCreate(action)
                return
            }
        }
        val local = adminCreateLocal.trim()
        val domain = adminCreateDomain.trim().lowercase(java.util.Locale.ROOT)
        val allowed = if (adminCreatePrivate) adminPrivateDomainOptions
            else adminOrdinaryDomainOptions
        val valid=if(adminCreatePrivate) AdminPrivatePrefixPolicy.valid(local)
            else local.matches(Regex("^[a-zA-Z0-9._-]{0,64}$"))
        if (!valid || allowed.none { it.domain == domain }) {
            adminCreateFailure = "邮箱前缀或域名格式无效。"
            return
        }
        val generation = adminGeneration.incrementAndGet()
        val requestEpoch = nativeAdminClient.requestEpoch()
        adminBusy = true
        adminError = ""
        adminCreateFailure = ""
        val privateMailbox = adminCreatePrivate
        val path = if (privateMailbox) "/api/admin/pieterj-mail/mailboxes"
            else "/api/admin/ordinary-inbox/mailboxes"
        val payload = JSONObject().put("domain",domain)
        if (local.isNotBlank())
            payload.put(if (privateMailbox) "local_part" else "local",local)
        adminIo.execute {
            val response = nativeAdminClient.post(path,payload, requestEpoch)
            runOnUiThread {
                if (!unlocked || adminGeneration.get() != generation) return@runOnUiThread
                adminBusy = false
                if (response.status == 201 &&
                    response.value?.optJSONObject("mailbox") != null) {
                    showAdminCreateDialog = false
                    adminCreateLocal = ""
                    adminSelectedMailbox = null
                    adminSelectedMessage = null
                    adminMessages = emptyList()
                    refreshNativeAdmin()
                } else {
                    adminCreateFailure = if(privateMailbox) AdminPrivatePrefixPolicy.failure(response.status,response.error)
                        else "管理员创建邮箱失败（HTTP ${response.status}；${response.error ?: "UNKNOWN"}）。"
                    adminError=adminCreateFailure
                    if(response.status==401) {
                        adminAuthenticated=false
                        adminLastServerVerifiedAtMs=0L
                        adminFastResumeBackgroundAtMs=0L
                        showAdminCreateDialog=false
                        refreshNativeAdmin()
                    }
                }
            }
        }
    }

    private fun logoutNativeAdmin() {
        adminTrustThisDevice=false;adminTrustDays=7
        showOrdinaryMailSearch=false
        showAdminMailSearch=false
        showInternalMail=false
        confirmAdminFriendsEntry=false
        showAdminVerificationCenter=false
        if (!unlocked || adminBusy || adminPasskeyBusy || adminSystemCredentialBusy || !adminAuthenticated) return
        val generation = adminGeneration.incrementAndGet()
        val requestEpoch = nativeAdminClient.requestEpoch()
        adminBusy = true
        adminIo.execute {
            val response = nativeAdminClient.post("/api/admin/logout", JSONObject(), requestEpoch)
            runOnUiThread {
                if (!unlocked || adminGeneration.get() != generation) return@runOnUiThread
                adminBusy = false
                if (response.status == 200) {
                    privateMailClient.clearLocalSession()
                    resetPrivateDraftIdentity()
                    clearPrivateCompose()
                    privateMailReady=false
                    adminAuthenticated = false
                    adminUsername = ""
                    adminMailboxes = emptyList()
                    adminMessages = emptyList()
                    adminSelectedMailbox = null
                    adminSelectedMessage = null
                    adminSelectedMessageId = null
                    adminPane = "mailboxes"
                    adminGlyphGeneration.incrementAndGet()
                    adminGlyphSnapshot=null
                    adminGlyphBuyTarget=null
                    adminGlyphBusy=false
                    adminManagedDomains = emptyList()
                    adminRecordedAddresses = emptyList()
                    adminActivationGeneration.incrementAndGet()
                    adminActivationTarget=null
                    adminActivationError=""
                    adminActivationNotice=""
        adminMutationNotice=""
                    adminSecurityState = null
        adminInventoryDomains = emptyList()
        adminInventoryStatus = ""
        adminSelectedDomain = null
        adminRegisteredAccounts = emptyList()
        adminSelectedRegistration = null
                    adminDeleteTarget = null
                    adminRevokeTrustedTarget = null
                    adminTotpRequired = false
                    adminRegPassword = ""
                    adminRegTotp = ""
                    adminRegPolicy = null
                    adminRegMessage = ""
                    showAdminRegConfirm = false
                    adminError = "已退出管理员会话。普通账号授权未更改。"
                    adminLoadedAt.clear()
                    workspacePrefs.edit().putString("last_workspace","ordinary").apply()
                    switchWorkspace(MailWorkspace.ORDINARY)
                } else adminError = "管理员退出失败：HTTP ${response.status}，未声称退出成功。"
            }
        }
    }

    private fun refreshAdminGlyphs() {
        if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
            adminPane!="glyphs" || adminGlyphBusy) return
        val generation=adminGlyphGeneration.incrementAndGet()
        val epoch=nativeAdminClient.requestEpoch()
        adminGlyphBusy=true
        adminGlyphError=""
        adminReadIo.execute {
            val res=nativeAdminClient.get("/api/admin/lucky-glyphs/status",epoch)
            val parsed=if(res.status==200 && res.value!=null)
                try { NativeGlyphModels.readAdministrator(res.value) } catch (_:Exception) { null }
                else null
            runOnUiThread {
                if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
                    adminPane!="glyphs" || adminGlyphGeneration.get()!=generation)
                    return@runOnUiThread
                adminGlyphBusy=false
                adminGlyphSnapshot=parsed
                adminGlyphError=if(parsed!=null) "" else
                    if(res.status in setOf(404,503))
                        "管理员字符服务尚未上线或暂不可用；不会显示虚假库存。"
                    else "字符读取失败 HTTP "+res.status+" · "+(res.error ?: "UNKNOWN")
            }
        }
    }

    private fun mutateAdminGlyph(action: String, id: String?=null) {
        if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
            adminPane!="glyphs" || adminGlyphBusy) return
        val path=when(action) {
            "checkin" -> "/api/admin/lucky-glyphs/checkin"
            "draw" -> "/api/admin/lucky-glyphs/draw"
            "equip" -> "/api/admin/lucky-glyphs/equip"
            "buy" -> "/api/admin/lucky-glyphs/shop/buy"
            else -> return
        }
        if(id!=null && !NativeGlyphModels.validId(id)) return
        val body=when(action) {
            "draw" -> JSONObject().put("idempotency_key",adminGlyphDrawId)
            "equip","buy" -> JSONObject().put("glyph_id",id ?: return)
            else -> JSONObject()
        }
        val generation=adminGlyphGeneration.incrementAndGet()
        val epoch=nativeAdminClient.requestEpoch()
        adminGlyphBusy=true
        adminGlyphError=""
        adminReadIo.execute {
            val res=nativeAdminClient.post(path,body,epoch)
            val parsed=if(res.status in 200..299 && res.value!=null)
                try { NativeGlyphModels.readAdministrator(res.value,action,id) } catch (_:Exception) { null }
                else null
            runOnUiThread {
                if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
                    adminPane!="glyphs" || adminGlyphGeneration.get()!=generation)
                    return@runOnUiThread
                adminGlyphBusy=false
                if(parsed!=null) {
                    adminGlyphSnapshot=parsed
                    if(action=="draw")adminGlyphDrawId=UUID.randomUUID().toString()
                } else adminGlyphError="服务器未确认 "+action+
                    "：HTTP "+res.status+"，"+(res.error ?: "UNKNOWN")
            }
        }
    }

    private fun expandAdminRegistrationHistory() {
        if(!unlocked || !adminAuthenticated || adminBusy ||
            adminRegistrationFetchLimit>=500 ||
            (adminPane!="users" && (adminPane!="records" || adminLedgerTab!="internal")))return
        adminRegistrationFetchLimit=500
        openAdminNativePane(adminPane,force=true)
    }

    private fun selectAdminLedgerTab(tab:String) {
        if(tab !in setOf("internal","external","reserved") || adminBusy ||
            !unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN)return
        if(adminLedgerTab==tab)return
        adminLedgerTab=tab
        openAdminNativePane("records")
    }

    private fun loadAdminExternalDetail(item:AdminExternalEmail) {
        if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
            adminPane!="records" || adminLedgerTab!="external" ||
            !AdminExternalEmailModels.validId(item.id) || adminExternalDetailBusy)return
        val generation=adminExternalDetailGeneration.incrementAndGet()
        val epoch=nativeAdminClient.requestEpoch()
        adminSelectedExternalEmail=item
        adminSelectedExternalDetail=null
        adminExternalDetailError=""
        adminExternalDetailBusy=true
        adminReadIo.execute {
            val result=nativeAdminClient.get("/api/admin/external-emails/"+item.id,epoch)
            val details=if(result.status==200)
                AdminExternalEmailModels.detail(result.value,item.id) else null
            runOnUiThread {
                if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
                    adminPane!="records" || adminLedgerTab!="external" ||
                    adminExternalDetailGeneration.get()!=generation ||
                    adminSelectedExternalEmail?.id!=item.id)return@runOnUiThread
                adminExternalDetailBusy=false
                adminSelectedExternalDetail=details
                adminExternalDetailError=if(details==null)
                    "外部邮箱详情未核验（HTTP "+result.status+"）" else ""
                if(result.status==401) {
                    adminAuthenticated=false
                    adminLoadedAt.clear()
                    adminSelectedExternalEmail=null
                    adminSelectedExternalDetail=null
                }
            }
        }
    }

    /** Only the existing server-owned recorded ID may reopen an administrator ordinary inbox. */
    private fun requestAdminMailboxActivation(intent: AdminMailboxActivationIntent) {
        if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
            adminBusy || adminPane !in setOf("mailboxes","records","activation") ||
            !AdminNativeModels.validId(intent.id))return
        adminActivationError=""
        adminActivationNotice=""
        adminMutationNotice=""
        adminActivationTarget=intent
    }

    private fun submitAdminMailboxActivation() {
        val intent=adminActivationTarget ?: return
        if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
            adminBusy || adminPane !in setOf("mailboxes","records","activation") ||
            !AdminNativeModels.validId(intent.id))return
        val generation=adminGeneration.incrementAndGet()
        val activationGeneration=adminActivationGeneration.incrementAndGet()
        val epoch=nativeAdminClient.requestEpoch()
        val sourcePane=adminPane
        adminBusy=true
        adminActivationError=""
        adminIo.execute {
            val body=if(intent.kind==AdminMailboxActivationKind.EXTERNAL)
                JSONObject().put("external_id",intent.id).put("confirm_address",intent.address)
            else JSONObject()
            val reply=nativeAdminClient.post(intent.endpoint,body,epoch)
            val confirmed=AdminMailboxActivationPolicy.confirmedMailbox(
                intent,reply.status,reply.value)
            runOnUiThread {
                if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
                    adminGeneration.get()!=generation ||
                    adminActivationGeneration.get()!=activationGeneration ||
                    adminActivationTarget!=intent || adminPane!=sourcePane)
                    return@runOnUiThread
                adminBusy=false
                if(reply.status==401) {
                    adminAuthenticated=false
                    adminActivationTarget=null
                    adminActivationError=""
                    adminRecordedAddresses=emptyList()
                    adminMailboxes=emptyList()
                    adminLoadedAt.clear()
                    adminError="管理员会话已失效，激活结果未确认；请重新验证后刷新。"
                    return@runOnUiThread
                }
                if(confirmed==null) {
                    adminActivationError=when(reply.status) {
                        403 -> "服务器拒绝本次操作（HTTP 403）。请核实管理员会话和邮箱权限。"
                        404 -> "登记记录已失效或不存在（HTTP 404）；请刷新使用记录。"
                        409 -> "当前地址已在使用、被保留或上游路由尚未清理（HTTP 409）。请刷新核查。"
                        429 -> "上游容量或激活频率受限（HTTP 429）；未确认恢复成功。"
                        503 -> "服务器或上游收件服务暂不可用（HTTP 503）；请核实实际状态。"
                        else -> "未取得可核验的激活回执（HTTP "+reply.status+
                            " / "+(reply.error ?: "UNKNOWN")+ "）。请先刷新，避免重复提交。"
                    }
                    return@runOnUiThread
                }
                // The exact response must contain a new server-owned mailbox ID
                // and the confirmed original address. No client-side route
                // creation, bypass of the reserved address, or old-mail recovery.
                adminMailboxes=adminMailboxes.filterNot {
                    !it.privateMailbox && it.address.equals(confirmed.address,ignoreCase=true)
                } + confirmed
                adminLoadedAt.remove("activation")
                adminLoadedAt.remove("records:reserved")
                adminLoadedAt.remove("records:external")
                adminLoadedAt.remove("records:internal")
                adminActivationTarget=null
                adminActivationError=""
                adminActivationNotice="服务器已确认重新激活 "+confirmed.address+
                    "；请注意到期时间，旧邮件不会恢复。"
                adminPane="mailboxes"
                openNativeAdminMailbox(confirmed)
            }
        }
    }

    @Composable
    private fun AdminMailboxActivationDialog() {
        val target=adminActivationTarget ?: return
        AlertDialog(
            onDismissRequest={
                if(!adminBusy) {adminActivationTarget=null;adminActivationError=""}
            },
            title={Text(if(target.kind==AdminMailboxActivationKind.EXTERNAL)
                "确认一键激活邮箱？" else "确认恢复已登记邮箱？")},
            text={
                Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Text(target.address,style=MaterialTheme.typography.titleSmall)
                    Text(if(target.kind==AdminMailboxActivationKind.EXTERNAL)
                        "将申请为此已登记地址建立管理员普通收件路由。新邮箱通常为短期有效，需按实际到期时间续期。"
                        else "将重新申请原地址的上游收件路由。仅恢复地址，不恢复已删除的历史邮件。")
                    Text("激活仍须通过服务器的永久保留、所有权、域名和上游容量检查；不保证一定成功。",
                        style=MaterialTheme.typography.bodySmall)
                    if(adminActivationError.isNotBlank())
                        Text(adminActivationError,color=MaterialTheme.colorScheme.error)
                }
            },
            confirmButton={
                TextButton(enabled=!adminBusy,onClick=::submitAdminMailboxActivation) {
                    Text(if(adminBusy)"正在提交…" else target.label)
                }
            },
            dismissButton={
                TextButton(enabled=!adminBusy,onClick={
                    adminActivationTarget=null;adminActivationError=""
                }) { Text("取消") }
            }
        )
    }

    private fun openAdminNativePane(pane: String,force:Boolean=false) {
        showOrdinaryMailSearch=false
        showAdminMailSearch=false
        showInternalMail=false
        confirmAdminFriendsEntry=false
        showAdminVerificationCenter=false
        if (!unlocked || !adminAuthenticated || adminBusy || adminPasskeyBusy ||
            pane !in setOf("mailboxes", "domains", "records", "activation", "security", "users", "registration")) return
        val cacheKey=if(pane=="records")"records:"+adminLedgerTab else pane
        val recent=adminLoadedAt[cacheKey]?.let {
            val elapsed=SystemClock.elapsedRealtime()-it
            elapsed in 0..60_000L
        }==true
        adminPane = pane
        adminActivationTarget=null
        adminActivationError=""
        adminSelectedDomain = null
        adminSelectedRegistration = null
        adminSelectedExternalEmail = null
        adminSelectedExternalDetail = null
        adminExternalDetailGeneration.incrementAndGet()
        adminExternalDetailBusy=false
        adminSelectedMailbox = null
        adminSelectedMessageId = null
        adminSelectedMessage = null
        adminMessageLoading = false
        adminInboxReadGeneration.incrementAndGet()
        adminDetailReadGeneration.incrementAndGet()
        adminInboxLoading=false
        adminMessages = emptyList()
        adminError = ""
        // A fresh admin pane must never reuse a step-up secret from another pane.
        if (pane != "registration") {
            adminRegPassword = ""
            adminRegTotp = ""
            showAdminRegConfirm = false
        } else if (!recent || force) {
            // Do not display an old cached policy as current when its refresh fails.
            adminRegPolicy = null
            adminRegMessage = ""
        }
        if(pane=="security"||pane=="registration") probeNativeAdminPasskeys(force=true)
        if(recent && !force && pane !in setOf("mailboxes","glyphs","activation"))return
        if(pane=="records" || pane=="activation") {
            adminActivationEvidenceReady=false
            adminActivationNotice=""
        adminMutationNotice=""
        }
        if (pane == "mailboxes") {
            refreshNativeAdmin()
            return
        }
        val generation = adminGeneration.incrementAndGet()
        val epoch = nativeAdminClient.requestEpoch()
        val recordTab=adminLedgerTab
        adminBusy = true
        if(pane=="domains") {
            adminInventoryStatus="正在读取独立域名托管库存…"
            adminInventoryDomains=emptyList()
            adminReadIo.execute {
                val reply=nativeAdminClient.get("/api/admin/domain-control/inventory", epoch)
                val records=if(reply.status==200)
                    AdminDomainInventoryModels.parse(reply.value) else emptyList()
                runOnUiThread {
                    if(!unlocked || !adminAuthenticated ||
                        generation!=adminGeneration.get() || adminPane!="domains")
                        return@runOnUiThread
                    adminInventoryDomains=records
                    adminInventoryStatus=when(reply.status) {
                        200 -> "托管库存已读取："+records.size+" 条 · 服务商标签不代表验证通过"
                        403 -> "该管理员没有托管库存的读取权限（HTTP 403）"
                        503 -> "独立托管库存未配置或暂不可用（HTTP 503）"
                        else -> "托管库存读取失败（HTTP "+reply.status+"）；其他域名记录保留"
                    }
                }
            }
        }
        adminIo.execute {
            val primary: NativeAdminClient.Reply
            val secondary: NativeAdminClient.Reply?
            when (pane) {
                "domains" -> {
                    primary = nativeAdminClient.get("/api/admin/pieterj-mail/status", epoch)
                    secondary = nativeAdminClient.get("/api/admin/ordinary-inbox/domains", epoch)
                }
                "activation" -> {
                    primary=nativeAdminClient.get(
                        "/api/admin/ordinary-inbox/recorded-addresses",epoch)
                    secondary=nativeAdminClient.get("/api/admin/ordinary-inbox/domains",epoch)
                }
                "records" -> {
                    val route=when(recordTab) {
                        "internal"->"/api/admin/account-registry/registrations?limit="+
                            adminRegistrationFetchLimit
                        "external"->"/api/admin/external-emails"
                        else->"/api/admin/ordinary-inbox/recorded-addresses"
                    }
                    primary = nativeAdminClient.get(route, epoch)
                    // An activation button needs a fresh server-approved
                    // ordinary-domain list; its failure keeps records read-only.
                    secondary = when(recordTab) {
                        "reserved" -> nativeAdminClient.get("/api/admin/ordinary-inbox/domains",epoch)
                        "external","internal" -> nativeAdminClient.get(
                            "/api/admin/ordinary-inbox/recorded-addresses",epoch)
                        else -> null
                    }
                }
                "registration" -> {
                    primary = nativeAdminClient.get("/api/admin/registration-control",epoch)
                    secondary = null
                }
                "users" -> {
                    primary = nativeAdminClient.get(
                        "/api/admin/account-registry/registrations?limit="+
                            adminRegistrationFetchLimit, epoch)
                    secondary = null
                }
                else -> {
                    primary = nativeAdminClient.get("/api/admin/2fa/status", epoch)
                    secondary = nativeAdminClient.get("/api/admin/trusted-devices", epoch)
                }
            }
            val tertiary=if(pane=="records" && recordTab in setOf("external","internal"))
                nativeAdminClient.get("/api/admin/ordinary-inbox/domains",epoch)
                else null
            val valid = primary.status == 200 &&
                (secondary == null || secondary.status == 200 ||
                    (pane=="records" && recordTab in setOf("reserved","external","internal")) ||
                    pane=="activation")
            val recordAllowedDomains=when {
                (pane=="activation" || (pane=="records" && recordTab=="reserved")) &&
                    secondary?.status==200 -> AdminDomainSelection.temporary(secondary.value)
                pane=="records" && recordTab in setOf("external","internal") &&
                    tertiary?.status==200 ->
                    AdminDomainSelection.temporary(tertiary.value)
                else -> emptyList()
            }
            val domains = if (pane == "domains" && valid)
                AdminManagementModels.domains(primary.value, secondary?.value) else emptyList()
            val records=when {
                valid && (pane=="activation" || (pane=="records" && recordTab=="reserved")) ->
                    AdminManagementModels.recordedAddresses(primary.value)
                valid && pane=="records" && recordTab in setOf("external","internal") &&
                    secondary?.status==200 ->
                    AdminManagementModels.recordedAddresses(secondary.value)
                else -> emptyList()
            }
            val external = if (pane == "records" && recordTab=="external" && valid)
                AdminExternalEmailModels.list(primary.value) else emptyList()
            val recordRegistrations=if(pane=="records" && recordTab=="internal" && valid)
                AdminRegistrationModels.parse(primary.value) else emptyList()
            val security = if (pane == "security" && valid)
                AdminManagementModels.security(primary.value, secondary?.value) else null
            val registrations = if (pane == "users" && valid)
                AdminRegistrationModels.parse(primary.value) else emptyList()
            runOnUiThread {
                if (!unlocked || generation != adminGeneration.get() || adminPane != pane ||
                    (pane=="records"&&recordTab!=adminLedgerTab))
                    return@runOnUiThread
                adminBusy = false
                if (primary.status == 401 || secondary?.status == 401 ||
                    tertiary?.status == 401) {
                    adminAuthenticated = false
                    adminRegPassword = ""
                    adminRegTotp = ""
                    adminRegPolicy = null
                    showAdminRegConfirm = false
                    adminLoadedAt.clear()
                    adminExternalEmails=emptyList()
                    adminSelectedExternalEmail=null
                    adminSelectedExternalDetail=null
                    adminMailboxes = emptyList()
                    adminManagedDomains = emptyList()
                    adminRecordedAddresses = emptyList()
                    adminActivationGeneration.incrementAndGet()
                    adminActivationTarget=null
                    adminActivationError=""
                    adminActivationNotice=""
        adminMutationNotice=""
                    adminSecurityState = null
        adminInventoryDomains = emptyList()
        adminInventoryStatus = ""
        adminSelectedDomain = null
        adminRegisteredAccounts = emptyList()
        adminSelectedRegistration = null
                    adminPane = "mailboxes"
                    adminDeleteTarget = null
                    adminRevokeTrustedTarget = null
                    adminError = "管理员会话已过期，需要独立管理员验证。"
                    return@runOnUiThread
                }
                if (!valid) {
                    if (pane == "registration") {
                        adminRegPolicy = null
                        adminRegPassword = ""
                        adminRegTotp = ""
                        showAdminRegConfirm = false
                        adminError = when(primary.status) {
                            503 -> "注册控制服务端尚未上线或数据库尚未迁移（HTTP 503）。本机不会修改注册状态。"
                            403 -> "服务器拒绝读取注册控制（HTTP 403）；需要有效管理员权限。"
                            else -> "注册控制服务器读取失败（HTTP ${primary.status} / ${primary.error ?: "UNKNOWN"}）；未修改注册状态。"
                        }
                    } else {
                        adminError = "原生管理员${when(pane){"domains"->"域名";"records"->"记录";"users"->"登记账户";else->"安全"}}数据加载失败，HTTP ${primary.status}/${secondary?.status ?: "-"}；未回退网页。"
                    }
                    return@runOnUiThread
                }
                when (pane) {
                    "domains" -> adminManagedDomains = domains
                    "activation" -> {
                        adminRecordedAddresses=records
                        adminOrdinaryDomainOptions=recordAllowedDomains
                        adminActivationEvidenceReady=secondary?.status==200
                        if(!adminActivationEvidenceReady)
                            adminActivationNotice="收信域名授权核验失败；激活入口已锁定。"
                    }
                    "records" -> when(recordTab) {
                        "external" -> {
                            adminExternalEmails=external
                            adminRecordedAddresses=records
                            adminOrdinaryDomainOptions=recordAllowedDomains
                            adminActivationEvidenceReady=
                                secondary?.status==200 && tertiary?.status==200
                            if(!adminActivationEvidenceReady)
                                adminActivationNotice="关联地址或域名核验失败；外部邮箱只能查看和复制。"
                        }
                        "reserved" -> {
                            adminRecordedAddresses = records
                            adminOrdinaryDomainOptions=recordAllowedDomains
                            adminActivationEvidenceReady=secondary?.status==200
                            if(secondary?.status!=200)
                                adminActivationNotice="域名允许列表读取失败；当前记录只读，不能申请激活。"
                        }
                        else -> {
                            adminRegisteredAccounts=recordRegistrations
                            adminRecordedAddresses=records
                            adminOrdinaryDomainOptions=recordAllowedDomains
                            adminActivationEvidenceReady=
                                secondary?.status==200 && tertiary?.status==200
                            if(!adminActivationEvidenceReady)
                                adminActivationNotice="平台注册记录可查看；邮箱恢复授权核验失败，激活不可用。"
                        }
                    }
                    "users" -> adminRegisteredAccounts = registrations
                    "registration" -> {
                        adminRegPolicy=primary.value
                        adminRegMode=primary.value?.optString("mode","open") ?: "open"
                        val start=primary.value?.optLong("start_at",0L) ?: 0L
                        adminRegStart=if(start>0L) try {
                            java.time.Instant.ofEpochMilli(start)
                                .atZone(java.time.ZoneId.systemDefault())
                                .toLocalDateTime()
                                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
                        }catch (_: Exception){""} else ""
                        adminRegOpen=(primary.value?.optInt("open_minutes",60) ?: 60)
                            .takeIf { it>0 }?.toString() ?: "60"
                        adminRegClosed=(primary.value?.optInt("closed_minutes",1380) ?: 1380)
                            .takeIf { it>0 }?.toString() ?: "1380"
                        adminRegQuota=if(primary.value?.isNull("max_accounts") == false)
                            primary.value?.optInt("max_accounts",0)?.takeIf{it>0}?.toString() ?: ""
                            else ""
                        adminRegMessage=""
                    }
                    else -> adminSecurityState = security
                }
                adminLoadedAt[cacheKey]=SystemClock.elapsedRealtime()
            }
        }
    }

    private fun updateNativeAdminMailbox(mailbox: AdminNativeMailbox, mode: String) {
        if (!unlocked || !adminAuthenticated || adminBusy ||
            !AdminNativeModels.validId(mailbox.id) ||
            adminSelectedMailbox?.id != mailbox.id) return
        if (mode !in setOf("star", "renew")) return
        if ((mode == "star") != mailbox.privateMailbox) return
        val generation = adminGeneration.incrementAndGet()
        val epoch = nativeAdminClient.requestEpoch()
        adminBusy = true
        adminError = ""
        adminIo.execute {
            val reply = if (mode == "star") nativeAdminClient.patch(
                "/api/admin/pieterj-mail/mailboxes/${mailbox.id}",
                JSONObject().put("is_starred", !mailbox.starred), epoch
            ) else nativeAdminClient.post(
                "/api/admin/ordinary-inbox/mailboxes/${mailbox.id}/renew",
                JSONObject().put("minutes", 30), epoch
            )
            runOnUiThread {
                if (!unlocked || generation != adminGeneration.get()) return@runOnUiThread
                adminBusy = false
                if (reply.status == 200 && reply.value?.optJSONObject("mailbox") != null) {
                    adminSelectedMailbox = null
                    adminSelectedMessageId = null
                    adminSelectedMessage = null
                    adminMessages = emptyList()
                    refreshNativeAdmin()
                } else adminError = "邮箱管理操作失败：HTTP ${reply.status} / ${reply.error ?: "UNKNOWN"}"
            }
        }
    }

    private fun deleteNativeAdminMailbox() {
        val target = adminDeleteTarget ?: return
        if (!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN || adminBusy ||
            !AdminNativeModels.validId(target.id) ||
            adminMailboxes.none { it.id == target.id && it.privateMailbox == target.privateMailbox }) return
        val generation = adminGeneration.incrementAndGet()
        val epoch = nativeAdminClient.requestEpoch()
        val route = if (target.privateMailbox)
            "/api/admin/pieterj-mail/mailboxes/${target.id}" else
            "/api/admin/ordinary-inbox/mailboxes/${target.id}"
        adminBusy = true
        adminDeleteError = ""
        adminMutationNotice = "正在等待服务器确认邮箱删除…"
        adminIo.execute {
            val reply = nativeAdminClient.delete(route, epoch)
            runOnUiThread {
                if (!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
                    generation != adminGeneration.get() || epoch!=nativeAdminClient.requestEpoch()) return@runOnUiThread
                adminBusy = false
                val value=reply.value
                if(reply.status==401){
                    adminMutationNotice=""
                    adminDeleteTarget=null
                    adminAuthenticated=false
                    adminLastServerVerifiedAtMs=0L
                    adminFastResumeBackgroundAtMs=0L
                    refreshNativeAdmin()
                    return@runOnUiThread
                }
                if (reply.status == 200 && value?.opt("deleted") == true &&
                    value.opt("id")==target.id && value.opt("cleanup_pending")!=true) {
                    adminMutationNotice="服务器已确认删除邮箱 "+target.address+"；正在同步邮箱列表。保留的历史登记不代表邮箱仍有效。"
                    adminDeleteTarget = null
                    adminInboxReadGeneration.incrementAndGet()
                    adminDetailReadGeneration.incrementAndGet()
                    adminDetailCache.clear()
                    adminSelectedMailbox = null
                    adminSelectedMessageId = null
                    adminSelectedMessage = null
                    adminMessages = emptyList()
                    adminMessagesLoaded=false
                    refreshNativeAdmin()
                } else {
                    adminDeleteError = if (value?.opt("cleanup_pending") == true)
                        "邮箱已停止收件，服务器路由清理尚未确认。可刷新核对，不会显示永久删除成功。"
                    else "删除未获服务器确认（HTTP ${reply.status} / ${reply.error ?: "UNKNOWN"}）。请刷新核对，勿盲目重复删除。"
                    adminMutationNotice=adminDeleteError
                }
            }
        }
    }

    private fun deleteNativeAdminMessage(mailbox:AdminNativeMailbox, detail:AdminNativeDetail) {
        if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||activeSection!=MailSection.ADMIN||
            adminBusy||adminSelectedMailbox?.id!=mailbox.id||
            adminSelectedMailbox?.privateMailbox!=mailbox.privateMailbox||
            adminSelectedMessageId!=detail.id||adminSelectedMessage?.id!=detail.id||
            !AdminNativeModels.validId(mailbox.id)||!AdminNativeModels.validId(detail.id))return
        val epoch=nativeAdminClient.requestEpoch()
        val generation=adminGeneration.incrementAndGet()
        adminBusy=true
        adminMutationNotice="正在等待服务器确认邮件删除…"
        val prefix=if(mailbox.privateMailbox)"pieterj-mail" else "ordinary-inbox"
        adminIo.execute {
            val reply=nativeAdminClient.delete("/api/admin/$prefix/mailboxes/${mailbox.id}/messages/${detail.id}",epoch)
            runOnUiThread {
                if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||
                    epoch!=nativeAdminClient.requestEpoch()||adminGeneration.get()!=generation)return@runOnUiThread
                adminBusy=false
                if(reply.status==401){
                    adminMutationNotice=""
                    adminAuthenticated=false
                    adminLastServerVerifiedAtMs=0L
                    adminFastResumeBackgroundAtMs=0L
                    refreshNativeAdmin()
                    return@runOnUiThread
                }
                val value=reply.value
                if(reply.status==200&&value?.opt("deleted")==true&&value.opt("id")==detail.id&&value.opt("mailbox_id")==mailbox.id){
                    adminMutationNotice="服务器已确认删除邮件；正在同步收件箱。"
                    adminInboxReadGeneration.incrementAndGet()
                    adminDetailReadGeneration.incrementAndGet()
                    adminDetailCache.clear()
                    if(adminSelectedMailbox?.id==mailbox.id&&adminSelectedMailbox?.privateMailbox==mailbox.privateMailbox){
                        adminSelectedMessage=null
                        adminSelectedMessageId=null
                        adminMessages=adminMessages.filterNot{it.id==detail.id}
                        openNativeAdminMailbox(mailbox)
                    }
                }else adminMutationNotice="邮件删除未获服务器确认（HTTP ${reply.status} / ${reply.error ?: "UNKNOWN"}）。请刷新核对，不会自动重试。"
            }
        }
    }

    /** Explicit selection, current mailbox only; existing exact server receipts remain authoritative. */
    private fun deleteNativeAdminBatch(mailbox:AdminNativeMailbox, ids:Set<String>) {
        if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||activeSection!=MailSection.ADMIN||
            adminBusy||!adminMessagesLoaded||adminInboxLoading||adminSelectedMailbox?.id!=mailbox.id||
            adminSelectedMailbox?.privateMailbox!=mailbox.privateMailbox||ids.isEmpty()||ids.size>50||
            !AdminNativeModels.validId(mailbox.id)||ids.any{!AdminNativeModels.validId(it)}||
            !adminMessages.map{it.id}.containsAll(ids))return
        val epoch=nativeAdminClient.requestEpoch()
        val generation=adminGeneration.incrementAndGet()
        val prefix=if(mailbox.privateMailbox)"pieterj-mail" else "ordinary-inbox"
        adminBusy=true
        adminMutationNotice="正在等待批量删除回执…"
        adminIo.execute {
            val confirmed=mutableSetOf<String>()
            var stopped=false
            var unauthorized=false
            for(id in ids) {
                if(epoch!=nativeAdminClient.requestEpoch()||generation!=adminGeneration.get()){stopped=true;break}
                val reply=nativeAdminClient.delete("/api/admin/$prefix/mailboxes/${mailbox.id}/messages/$id",epoch)
                val v=reply.value
                if(reply.status==200&&v?.opt("deleted")==true&&v.opt("id")==id&&v.opt("mailbox_id")==mailbox.id)confirmed.add(id)
                else {unauthorized=reply.status==401;stopped=true;break}
            }
            runOnUiThread {
                if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||
                    epoch!=nativeAdminClient.requestEpoch()||generation!=adminGeneration.get())return@runOnUiThread
                adminBusy=false
                adminMutationNotice="服务器确认删除 ${confirmed.size}/${ids.size} 封。"+if(stopped)"其余未确认，已停止；请刷新核对，不自动重试。" else "正在同步。"
                adminInboxReadGeneration.incrementAndGet()
                adminDetailReadGeneration.incrementAndGet()
                adminDetailCache.clear()
                if(unauthorized){adminAuthenticated=false;adminLastServerVerifiedAtMs=0L;refreshNativeAdmin();return@runOnUiThread}
                if(adminSelectedMailbox?.id==mailbox.id&&adminSelectedMailbox?.privateMailbox==mailbox.privateMailbox){
                    adminMessages=adminMessages.filterNot{it.id in confirmed}
                    openNativeAdminMailbox(mailbox)
                }
            }
        }
    }

    private fun revokeNativeAdminTrustedDevice() {
        val target = adminRevokeTrustedTarget ?: return
        if (!unlocked || !adminAuthenticated || adminBusy || adminPane != "security" ||
            !AdminNativeModels.validId(target.id) ||
            adminSecurityState?.trustedDevices?.none { it.id == target.id } != false) return
        val generation = adminGeneration.incrementAndGet()
        val epoch = nativeAdminClient.requestEpoch()
        adminBusy = true
        adminError = ""
        adminIo.execute {
            val reply = nativeAdminClient.post(
                "/api/admin/trusted-devices/${target.id}/revoke", JSONObject(), epoch)
            runOnUiThread {
                if (!unlocked || generation != adminGeneration.get()) return@runOnUiThread
                adminBusy = false
                if (reply.status == 200 && reply.value?.optBoolean("revoked") == true) {
                    adminRevokeTrustedTarget = null
                    openAdminNativePane("security")
                } else adminError = "可信设备撤销失败（HTTP ${reply.status} / ${reply.error ?: "UNKNOWN"}）；不会声称已撤销。"
            }
        }
    }

    @Composable
    private fun NativeAdminTrustedRevokeDialog() {
        val target = adminRevokeTrustedTarget ?: return
        AlertDialog(
            onDismissRequest = {
                if (!adminBusy) adminRevokeTrustedTarget = null
            },
            title = { Text("撤销管理员可信设备？") },
            text = {
                Text("设备：${target.label.ifBlank{"未命名设备"}}。撤销后该设备将无法继续凭可信设备令牌跳过 2FA。此操作不修改普通账号设备授权。")
            },
            confirmButton = {
                Button(enabled = !adminBusy, onClick = ::revokeNativeAdminTrustedDevice) {
                    Text(if(adminBusy) "正在等待服务器…" else "确认撤销")
                }
            },
            dismissButton = {
                TextButton(enabled = !adminBusy, onClick = {
                    adminRevokeTrustedTarget = null
                }) { Text("取消") }
            }
        )
    }

    @Composable
    private fun ForwardEmailDomainEntry() {
        var opened by remember { mutableStateOf(false) }
        var input by remember { mutableStateOf("") }
        var owns by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf<ForwardEmailDomainPolicy.State?>(null) }
        var notice by remember { mutableStateOf("") }
        val normalized=ForwardEmailDomainPolicy.normalize(input)
        var confirmAction by remember { mutableStateOf("") }
        fun request(action:String) {
            val domain=normalized ?: return
            if(busy || adminBusy || !unlocked || !adminAuthenticated ||
                workspace!=MailWorkspace.ADMIN || adminPane!="domains" || (action!="status"&&!ForwardEmailDomainPolicy.permitted(action,result,owns)))return
            val generation=adminGeneration.get()
            val ownershipConfirmed=owns
            val epoch=nativeAdminClient.requestEpoch()
            busy=true;result=null;notice="正在向服务器核验…"
            adminIo.execute {
                val outcome=runCatching {
                    val route="/api/admin/pieterj-mail/status"
                    val before=nativeAdminClient.get(route,epoch)
                    if(before.status!=200) Pair<ForwardEmailDomainPolicy.State?,String>(null,"状态读取失败（HTTP ${before.status}）；未提交登记。")
                    else {
                        val old=ForwardEmailDomainPolicy.lookup(before.value,domain)
                        if(old==null) Pair(null,"服务器状态格式不完整；未提交登记。")
                        else if(action=="status" || !ForwardEmailDomainPolicy.permitted(action,old,ownershipConfirmed)) Pair(old,"服务器状态已读取；不满足操作条件时不会提交修改。")
                        else {
                            val reply=if(action=="register") nativeAdminClient.post("/api/admin/pieterj-mail/domains",
                                JSONObject().put("domain",domain).put("ingress","forwardemail_webhook"),epoch)
                            else nativeAdminClient.patch("/api/admin/pieterj-mail/domains/"+domain,
                                JSONObject().put("enabled",action=="reenable"),epoch)
                            val after=nativeAdminClient.get(route,epoch)
                            val verified=if(after.status==200)ForwardEmailDomainPolicy.lookup(after.value,domain) else null
                            if(verified!=null && verified.state!="absent")
                                Pair(verified,if(reply.status in 200..299) "已重新读取服务器状态。" else "操作响应 HTTP ${reply.status}；以下为重新读取的实际状态。")
                            else Pair(null,"登记未获服务器状态确认（HTTP ${reply.status}）；请先刷新，勿重复提交。")
                        }
                    }
                }.getOrElse { Pair(null,"请求未获确认，请先刷新域名状态。") }
                runOnUiThread {
                    busy=false
                    if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
                        adminPane!="domains" || generation!=adminGeneration.get() || !opened) {
                        result=null;notice="";return@runOnUiThread
                    }
                    result=outcome.first;notice=outcome.second
                }
            }
        }
        OutlinedButton(enabled=adminAuthenticated&&!adminBusy,
            modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp),
            onClick={input="";owns=false;result=null;notice="";opened=true}) {
            Text("新增收件域名 · Forward Email")
        }
        if(opened) AlertDialog(
            onDismissRequest={if(!busy){opened=false;result=null;notice="";input=""}},
            title={Text("管理员收件域名接入")},
            text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("仅登记管理员私有收件域名。须先完成 Forward Email 的 MX/TXT 及 webhook 配置；不会修改 DNS 或直接激活。")
                OutlinedTextField(value=input,onValueChange={input=it.take(253);result=null;notice="";owns=false},
                    enabled=!busy,label={Text("域名（不含 @）")},singleLine=true,
                    modifier=Modifier.fillMaxWidth())
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(checked=owns,onCheckedChange={owns=it},enabled=!busy)
                    Text("确认我拥有此域名，并可管理 Forward Email 路由。")
                }
                TextButton(enabled=normalized!=null&&!busy&&!adminBusy,onClick={request("status")}){Text("刷新服务器状态")}
                if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
                result?.let { state ->
                    Text(when(state.state) {
                        "active" -> "服务器已确认启用"
                        "pending" -> "待验证邮件 · 暂不可创建邮箱"
                        "disabled" -> "域名已停用；需要重新验证"
                        else -> "尚未登记"
                    })
                    state.probe?.let { probe ->
                        Text("从外部邮箱发送一封普通验证邮件到：")
                        SelectionContainer { Text(probe) }
                        TextButton(onClick={
                            val clipboard=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip=ClipData.newPlainText("验证地址",probe)
                            if(android.os.Build.VERSION.SDK_INT>=33) {
                                clip.description.extras=android.os.PersistableBundle().apply{
                                    putBoolean("android.content.extra.IS_SENSITIVE",true)
                                }
                            }
                            clipboard.setPrimaryClip(clip)
                        }) { Text("复制验证地址") }
                        TextButton(enabled=!busy,onClick={
                            if(unlocked && adminAuthenticated && workspace==MailWorkspace.ADMIN && adminPane=="domains") {
                                val uri=Uri.parse("mailto:"+probe+"?subject="+Uri.encode("Orbit domain verification")+"&body="+Uri.encode("Domain verification"))
                                runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SENDTO,uri),"选择外部邮箱")) }
                                    .onFailure { notice="未找到邮件应用，请复制验证地址后使用外部邮箱。"}
                            }
                        }) { Text("编写验证邮件") }
                        Text("发送后刷新状态；仅服务器确认 active 后才允许创建管理员邮箱。")
                    }
                    if(ForwardEmailDomainPolicy.permitted("disable",state,owns)) {
                        TextButton(enabled=!busy&&!adminBusy,onClick={confirmAction="disable"}){Text("停用该域名")}
                    }
                    if(ForwardEmailDomainPolicy.permitted("reenable",state,owns)) {
                        TextButton(enabled=!busy&&!adminBusy,onClick={confirmAction="reenable"}){Text("重新验证域名")}
                    }
                }
            }},
            confirmButton={Button(enabled=normalized!=null&&owns&&!busy&&!adminBusy&&result?.state=="absent",
                onClick={request("register")}){Text("登记域名")}},
            dismissButton={TextButton(enabled=!busy,onClick={
                opened=false;result=null;notice="";input="";openAdminNativePane("domains",force=true)
            }){Text("关闭")}}
        )
        if(opened && confirmAction.isNotEmpty()) AlertDialog(
            onDismissRequest={confirmAction=""},
            title={Text(if(confirmAction=="disable")"确认停用域名？" else "重新验证域名？")},
            text={Text(if(confirmAction=="disable")"停用后该域名不再允许创建管理员邮箱或接收新邮件。不会删除现有邮件。" else "服务器将生成新的随机验证地址；必须重新完成真实邮件投递。")},
            confirmButton={Button(onClick={val action=confirmAction;confirmAction="";request(action)}){Text("确认")}},
            dismissButton={TextButton(onClick={confirmAction=""}){Text("取消")}}
        )
    }

    @Composable
    private fun AdminDomainDetailsDialog() {
        val item=adminSelectedDomain ?: return
        val inventory=adminInventoryDomains.firstOrNull { it.domain==item.domain }
        AlertDialog(
            onDismissRequest={adminSelectedDomain=null},
            title={Text("域名详情 · "+item.domain,maxLines=2)},
            text={
                Column(
                    modifier=Modifier.heightIn(max=420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(9.dp)
                ) {
                    Text("归并来源："+item.sources.joinToString(" / "))
                    Text("优先来源："+item.source+" · "+
                        (if(item.source=="托管库存")"证据状态：" else "登记状态：")+item.state)
                    Text("来源重复只算一个域名；网站绑定、邮件配置、申请记录均不等于已证实拥有。",
                        style=MaterialTheme.typography.bodySmall)
                    if(item.ingress.isNotBlank())Text("收件接入："+item.ingress)
                    if(inventory==null) {
                        Text("此域名来自邮箱或网站登记数据；独立托管库存未提供可用元数据。",
                            style=MaterialTheme.typography.bodySmall)
                    } else {
                        Text("注册商："+inventory.registrar.ifBlank{"未登记"})
                        Text("DNS 服务商："+inventory.dnsProvider.ifBlank{"未登记"})
                        Text("网站托管："+inventory.websiteHost.ifBlank{"未登记"})
                        Text("邮箱服务商："+inventory.emailProvider.ifBlank{"未登记"})
                        Text("证据来源："+inventory.evidenceSource.ifBlank{"未知"})
                        Text("检测状态："+inventory.evidenceStatus.ifBlank{"未验证"})
                        if(inventory.pagesStatus.isNotBlank())
                            Text("Pages 状态："+inventory.pagesStatus)
                        if(inventory.zoneStatus.isNotBlank())
                            Text("DNS 区域状态："+inventory.zoneStatus)
                        Text("历史收件配置标记："+if(inventory.mailConfigured)"是" else "否")
                        if(inventory.evidenceNote.isNotBlank())
                            Text("检测说明："+inventory.evidenceNote)
                        if(inventory.notes.isNotBlank()) {
                            Text("登记备注",style=MaterialTheme.typography.titleSmall)
                            SelectionContainer { Text(inventory.notes) }
                        }
                        Text("服务商、配置标记及人工备注均非当前 DNS、注册权或真实收件验证；这里不会修改 DNS。",
                            style=MaterialTheme.typography.bodySmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton={TextButton(onClick={
                val clipboard=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("域名",item.domain))
            }){Text("复制域名")}},
            dismissButton={TextButton(onClick={adminSelectedDomain=null}){Text("关闭")}}
        )
    }

    /** Mutate a usage record only; never a mailbox or underlying account. */
    private fun mutateUsageRecord(id:String,external:Boolean,body:JSONObject?,onDone:(Boolean,String)->Unit) {
        if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||adminBusy||!AdminNativeModels.validId(id))return
        val pane=adminPane
        if(pane!="records"&&pane!="users")return
        val selectedExternal=adminSelectedExternalEmail
        if(external && (pane!="records"||adminLedgerTab!="external"||adminSelectedExternalDetail?.registrations?.none{it.id==id}!=false))return
        if(!external && adminSelectedRegistration?.id!=id)return
        val epoch=nativeAdminClient.requestEpoch()
        val path=if(external)"/api/admin/external-emails/registrations/"+id else "/api/admin/account-registry/registrations/"+id
        adminBusy=true
        adminReadIo.execute {
            val result=if(body==null)nativeAdminClient.delete(path,epoch) else nativeAdminClient.patch(path,body,epoch)
            val ok=result.status==200 && if(body==null)result.value?.optBoolean("deleted")==true&&result.value?.optString("id")==id else result.value?.optJSONObject("registration")?.optString("id")==id
            runOnUiThread {
                if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||epoch!=nativeAdminClient.requestEpoch())return@runOnUiThread
                adminBusy=false
                if(result.status==401){adminAuthenticated=false;adminLoadedAt.clear();adminSelectedRegistration=null;adminSelectedExternalEmail=null;adminSelectedExternalDetail=null;adminError="管理员会话已过期";return@runOnUiThread}
                if(adminPane!=pane)return@runOnUiThread
                onDone(ok,if(ok)"服务器已确认" else "未完成（HTTP "+result.status+"）")
                if(ok) {
                    if(external && selectedExternal!=null && adminSelectedExternalEmail?.id==selectedExternal.id)loadAdminExternalDetail(selectedExternal)
                    else if(!external){adminSelectedRegistration=null;openAdminNativePane(pane,force=true)}
                }
            }
        }
    }

    @Composable
    private fun AdminRegistrationDetailDialog() {
        val entry=adminSelectedRegistration ?: return
        var action by remember(entry.id) { mutableStateOf("") }
        if(action.isNotBlank()) {
            UsageRecordEditDialog(entry.service,entry.accountLabel,entry.note,entry.lifecycle,action=="delete",adminBusy,
                onDismiss={action=""},onSubmit={body,done->mutateUsageRecord(entry.id,false,body,done)})
            return
        }
        AlertDialog(
            onDismissRequest={adminSelectedRegistration=null},
            title={Text("账户登记详情")},
            text={
                Column(
                    modifier=Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(9.dp)
                ) {
                    Text(entry.service.ifBlank{"未命名服务"},
                        style=MaterialTheme.typography.titleLarge)
                    Text("账户标签："+entry.accountLabel.ifBlank{"未设置"})
                    SelectionContainer { Text("关联邮箱："+entry.address) }
                    Text("邮箱类型："+if(entry.source=="pieterj")"固定邮箱" else "临时邮箱")
                    Text("状态："+entry.status+" · 阶段："+entry.lifecycle)
                    if(entry.registeredAt>0) Text("登记时间："+formatNativeMessageTime(entry.registeredAt),
                        style=MaterialTheme.typography.bodySmall)
                    if(entry.reviewedAt>0) Text("最近复核："+formatNativeMessageTime(entry.reviewedAt),
                        style=MaterialTheme.typography.bodySmall)
                    if(entry.note.isNotBlank()) {
                        Text("登记备注",style=MaterialTheme.typography.titleSmall)
                        SelectionContainer { Text(entry.note) }
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled=!adminBusy,onClick={action="edit"}){Text("修改记录")}
                        TextButton(enabled=!adminBusy,onClick={action="delete"}){Text("删除记录",color=MaterialTheme.colorScheme.error)}
                    }
                    Text("本页是已登记账户信息；平台用户总数、密码、令牌及恢复码不会在此展示。",
                        style=MaterialTheme.typography.labelSmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton={
                TextButton(onClick={
                    val clipboard=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("登记邮箱",entry.address))
                }) { Text("复制邮箱") }
            },
            dismissButton={TextButton(onClick={adminSelectedRegistration=null}) { Text("关闭") }}
        )
    }


    private fun submitAdminRegistrationControl(usePasskey:Boolean=false) {
        if (!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
            adminPane!="registration" || adminBusy || adminPasskeyBusy || adminSystemCredentialBusy || adminRegPolicy==null) return
        val revision=adminRegPolicy?.optInt("revision",0) ?: 0
        if(revision<=0 || (!usePasskey && adminRegPassword.isBlank())) {
            adminRegMessage="需先读取服务器配置，并输入当前管理员密码。"
            return
        }
        val mode=adminRegMode
        if(mode !in setOf("open","closed","once","cycle","pause_once"))return
        val timed=mode=="once" || mode=="cycle" || mode=="pause_once"
        val start=if(timed) try {
            java.time.LocalDateTime.parse(adminRegStart.trim(),
                java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (_: Exception) { -1L } else 0L
        val minutes=if(timed && mode!="pause_once")adminRegOpen.toIntOrNull() ?: -1 else 0
        val closed=if(mode=="cycle" || mode=="pause_once")
            adminRegClosed.toIntOrNull() ?: -1 else 0
        val quota=if(mode=="closed"||adminRegQuota.isBlank())null else adminRegQuota.toIntOrNull()
        if((timed&&(start<1577836800000L ||
            (mode!="pause_once"&&minutes !in 1..43200) ||
            ((mode=="cycle"||mode=="pause_once")&&closed !in 1..43200))) ||
            (mode!="closed" && adminRegQuota.isNotBlank() && (quota==null || quota !in 1..10000))) {
            adminRegMessage="时间、开放/关闭时长或名额无效，请检查。"
            return
        }
        val body=JSONObject().put("revision",revision).put("mode",mode)
            .put("start_at",if(timed)start else JSONObject.NULL)
            .put("open_minutes",minutes).put("closed_minutes",closed)
            .put("max_accounts",quota ?: JSONObject.NULL)
        if(usePasskey){
            adminRegPassword="";adminRegTotp=""
            beginRegistrationPolicyPasskey(body,revision)
            return
        }
        body.put("current_password",adminRegPassword)
            .put("current_totp",adminRegTotp)
        adminBusy=true
        adminRegMessage="正在验证并更新服务端注册策略…"
        val generation=adminGeneration.incrementAndGet()
        val epoch=nativeAdminClient.requestEpoch()
        adminIo.execute {
            val result=nativeAdminClient.post("/api/admin/registration-control",body,epoch)
            runOnUiThread {
                if(!unlocked || !adminAuthenticated || workspace!=MailWorkspace.ADMIN ||
                    generation!=adminGeneration.get())return@runOnUiThread
                adminBusy=false
                adminRegPassword=""
                adminRegTotp=""
                if(result.status==200 && result.value!=null) {
                    adminRegPolicy=result.value
                    adminRegMessage="服务器已保存。网页和 APK 共用本规则。"
                    adminLoadedAt.remove("registration")
                } else {
                    adminRegMessage="注册规则未保存（HTTP " + result.status +
                        " / "+(result.error?:"UNKNOWN")+"）；如其他设备修改过规则，请刷新。"
                    if(result.status==401) {
                        adminAuthenticated=false
                        adminRegPolicy=null
                        showAdminRegConfirm=false
                    }
                }
            }
        }
    }

    private fun beginRegistrationPolicyPasskey(policy:JSONObject,revision:Int) {
        if(!unlocked||!adminAuthenticated||workspace!=MailWorkspace.ADMIN||adminPane!="registration"||
           adminBusy||adminPasskeyBusy||adminPasskeyProbeBusy||adminSystemCredentialBusy)return
        if(adminPasskeyCapability?.signIn!=true||adminPasskeyEnrollment?.policyReady!=true){
            adminRegMessage="服务器尚未确认通行密钥可用于注册管理，请重新核验。"
            probeNativeAdminPasskeys(force=true);return
        }
        if(adminPasskeyProbeAtMs<=0L||SystemClock.elapsedRealtime()-adminPasskeyProbeAtMs !in 0..300_000L){
            adminRegMessage="请重新核验通行密钥后再保存。";probeNativeAdminPasskeys(force=true);return
        }
        val epoch=nativeAdminClient.requestEpoch()
        val generation=adminPasskeyGeneration.incrementAndGet()
        val prefix="/api/admin/passkeys/registration-control"
        adminBusy=true;adminPasskeyBusy=true;adminRegMessage="正在验证通行密钥…"
        fun current()=unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&adminPane=="registration"&&
            activeSection==MailSection.ADMIN&&epoch==nativeAdminClient.requestEpoch()&&adminPasskeyGeneration.get()==generation
        fun finish(message:String){adminBusy=false;adminPasskeyBusy=false;adminRegMessage=message}
        adminReadIo.execute {
            val response=nativeAdminClient.post(prefix+"/options",JSONObject().put("policy",policy),epoch)
            val challenge=if(response.status==200)NativeAdminPasskeyGateway.Challenge.parse(response.value,false) else null
            runOnUiThread {
                if(!current())return@runOnUiThread
                if(challenge==null){finish(NativeAdminPasskeyGateway.serverFeedback(response.status,response.value?.optString("error").orEmpty().ifBlank{response.error.orEmpty()}));probeNativeAdminPasskeys(force=true);return@runOnUiThread}
                if(!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){
                    finish("应用已不在前台 [APP_NOT_RESUMED]；请返回后手动重新发起。")
                    return@runOnUiThread
                }
                adminPasskeySheetAtMs=SystemClock.elapsedRealtime()
                nativeAdminPasskeys.signIn(challenge){credential,error->
                    if(adminPasskeyGeneration.get()==generation)adminPasskeySheetAtMs=0L
                    if(current()){
                        if(credential==null){
                            finish(error?:"验证未完成。")
                            if(!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)){
                                lock()
                                adminPasskeyNotice=error?:"通行密钥验证未完成。"
                            } else probeNativeAdminPasskeys(force=true)
                        }
                        else adminReadIo.execute {
                            val verified=nativeAdminClient.post(prefix+"/verify",credential.put("policy",policy),epoch)
                            runOnUiThread {
                                if(current()){
                                    val result=verified.value
                                    if(verified.status==200&&result?.optBoolean("enabled")==true&&result.optInt("revision")==revision+1){
                                        adminRegPolicy=result;adminLoadedAt.remove("registration")
                                        finish("服务器已保存；网页与应用共用规则。")
                                    }else finish("保存未确认，请刷新（HTTP "+verified.status+"）")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun NativeRegistrationControlContent() {
        Column(modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            var passwordFallback by remember { mutableStateOf(false) }
            var confirmPasskey by remember { mutableStateOf(false) }
            var passkeyHelpExpanded by remember(adminUsername){mutableStateOf(false)}
            Text("仅影响新用户注册；已有账号不受影响。",
                style=MaterialTheme.typography.bodySmall)
            val policy=adminRegPolicy
            if(policy==null) {
                Text("暂未取得服务器规则。可能尚未部署或迁移。",
                    style=MaterialTheme.typography.bodyMedium)
                if(adminError.isNotBlank())Text(adminError,
                    color=MaterialTheme.colorScheme.error)
                return@Column
            }
            Text(if(policy.optBoolean("open"))"当前：开放中" else "当前：已暂停",
                style=MaterialTheme.typography.titleMedium)
            Text("本轮已注册："+policy.optInt("used")+
                " · 剩余："+if(policy.isNull("remaining"))"不设额外上限"
                        else policy.optInt("remaining").toString(),
                style=MaterialTheme.typography.bodySmall)
            val next=policy.optLong("next_transition_at",0L)
            if(next>0L)Text("下次自动切换："+formatNativeMessageTime(next),
                style=MaterialTheme.typography.bodySmall)
            Box {
                OutlinedButton(enabled=!adminBusy,
                    onClick={adminRegMenuOpen=true}) {
                    Text(when(adminRegMode){
                        "closed"->"立即暂停（手动恢复）"
                        "once"->"指定时间开放一次"
                        "pause_once"->"指定时间关闭，到期自动开放"
                        "cycle"->"周期性开放与关闭"
                        else->"持续开放"
                    }+" ▾")
                }
                DropdownMenu(expanded=adminRegMenuOpen,
                    onDismissRequest={adminRegMenuOpen=false}) {
                    listOf(
                        "open" to "持续开放",
                        "closed" to "立即暂停（手动恢复）",
                        "once" to "定时开放一次",
                        "pause_once" to "定时关闭一次，到期自动开放",
                        "cycle" to "周期开放/关闭"
                    ).forEach { item ->
                        DropdownMenuItem(text={Text(item.second)},
                            onClick={adminRegMode=item.first;adminRegMenuOpen=false})
                    }
                }
            }
            if(adminRegMode=="once"||adminRegMode=="cycle"||
                adminRegMode=="pause_once"){
                OutlinedTextField(value=adminRegStart,
                    onValueChange={adminRegStart=it.take(16)},
                    label={Text(if(adminRegMode=="pause_once")
                        "计划关闭时间（本机时区）" else "首次开放时间（本机时区）")},
                    placeholder={Text("2026-11-09T09:00")},
                    singleLine=true,modifier=Modifier.fillMaxWidth())
                if(adminRegMode!="pause_once"){
                    OutlinedTextField(value=adminRegOpen,
                        onValueChange={adminRegOpen=it.filter(Char::isDigit).take(5)},
                        label={Text("开放分钟数（1–43200）")},
                        singleLine=true,modifier=Modifier.fillMaxWidth())
                }
                if(adminRegMode=="cycle"||adminRegMode=="pause_once") {
                    OutlinedTextField(value=adminRegClosed,
                        onValueChange={adminRegClosed=it.filter(Char::isDigit).take(5)},
                        label={Text("每次关闭分钟数（1–43200）")},
                        singleLine=true,modifier=Modifier.fillMaxWidth())
                }
            }
            if(adminRegMode!="closed"){
                OutlinedTextField(value=adminRegQuota,
                    onValueChange={adminRegQuota=it.filter(Char::isDigit).take(5)},
                    label={Text("每轮开放名额（1–10000，留空不额外限制）")},
                    singleLine=true,modifier=Modifier.fillMaxWidth())
            }
            HorizontalDivider()
            Text(adminPasskeyEnrollmentNotice,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Button(enabled=!adminBusy&&!adminPasskeyBusy&&!adminPasskeyProbeBusy&&adminPasskeyCapability?.signIn==true&&adminPasskeyEnrollment?.policyReady==true,
                onClick={confirmPasskey=true},modifier=Modifier.fillMaxWidth()){Text("通行密钥 · 验证并保存")}
            if(confirmPasskey)AlertDialog(onDismissRequest={confirmPasskey=false},title={Text("确认修改注册规则？")},
                text={Text("仅影响新用户。接下来使用系统通行密钥验证本次修改。")},
                confirmButton={TextButton(onClick={confirmPasskey=false;submitAdminRegistrationControl(true)}){Text("继续验证")}},
                dismissButton={TextButton(onClick={confirmPasskey=false}){Text("取消")}})
            TextButton(onClick={passkeyHelpExpanded=!passkeyHelpExpanded}){Text(if(passkeyHelpExpanded)"收起兼容方式" else "通行密钥兼容方式 ▾")}
            if(passkeyHelpExpanded){
            TextButton(enabled=!adminBusy&&!adminPasskeyBusy&&!adminSystemCredentialBusy,onClick={
                openAdvancedAdminWebsite("https://inbox.kango99w.de/admin/#admin-screen=admin-registration-panel")
            }){Text("在系统浏览器使用通行密钥授权")}
            Text("网页需独立登录并重新确认规则；不会自动提交本页草稿。返回后刷新服务器规则。",
                style=MaterialTheme.typography.labelSmall)
            if(adminPasskeyEnrollment?.policyReady!=true){
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled=!adminBusy&&!adminPasskeyProbeBusy,onClick={probeNativeAdminPasskeys(force=true)}){Text("重新核验")}
                    TextButton(enabled=!adminBusy&&!adminPasskeyBusy,onClick={openAdminNativePane("security")}){Text("管理通行密钥")}
                }
            }
            }
            TextButton(enabled=!adminBusy,onClick={passwordFallback=!passwordFallback;if(!passwordFallback){adminRegPassword="";adminRegTotp=""}}){Text(if(passwordFallback)"收起密码和 2FA" else "使用密码和 2FA ▾")}
            if(passwordFallback){
            OutlinedTextField(value=adminRegPassword,
                onValueChange={adminRegPassword=it.take(128)},
                label={Text("管理员当前密码 · 必填")},
                visualTransformation=PasswordVisualTransformation(),
                singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(value=adminRegTotp,
                onValueChange={adminRegTotp=it.filter(Char::isDigit).take(6)},
                label={Text("管理员 2FA（已启用时必填）")},
                singleLine=true,modifier=Modifier.fillMaxWidth())
            Button(enabled=!adminBusy && adminRegPassword.isNotBlank(),
                onClick={showAdminRegConfirm=true},
                modifier=Modifier.fillMaxWidth()) {
                Text(if(adminBusy)"服务器验证中…" else "验证并保存规则")
            }
            }
            if(adminRegMessage.isNotBlank())Text(adminRegMessage,style=MaterialTheme.typography.bodySmall)
            Text("时间与名额由服务器执行。",style=MaterialTheme.typography.labelSmall)
        }
    }

    @Composable
    private fun NativeAdminManagementContent() {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { openAdminNativePane("mailboxes") }) {
                    Text("‹ 邮箱")
                }
                Text(when(adminPane) {
                    "domains" -> "域名管理"
                    "records" -> "邮箱使用记录"
                    "activation" -> "一键激活邮箱"
                    "users" -> "用户与登记详情"
                    "registration" -> "新用户注册控制"
                    else -> "管理员安全中心"
                }, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f))
                TextButton(enabled = !adminBusy, onClick = {
                    openAdminNativePane(adminPane,force=true)
                }) {
                    Text("刷新")
                }
            }
            HorizontalDivider()
            if(adminPane=="security" && adminPasskeyReauthAction.isNotBlank())
                NativePasskeyReauthDialog()
            when (adminPane) {
                "domains" -> Column(modifier=Modifier.fillMaxSize()) {
                    ForwardEmailDomainEntry()
                    AdminDomainManagement(
                    rows=AdminDomainInventoryModels.combine(
                        adminManagedDomains,adminInventoryDomains),
                    inventoryStatus=adminInventoryStatus,
                    inventory=adminInventoryDomains,
                    onSelect={adminSelectedDomain=it},
                    search=adminDomainSearch,setSearch={adminDomainSearch=it},
                    source=adminDomainSourceFilter,setSource={adminDomainSourceFilter=it},
                    state=adminDomainStateFilter,setState={adminDomainStateFilter=it},
                    expanded=adminDomainFiltersExpanded,
                    onExpand={adminDomainFiltersExpanded=!adminDomainFiltersExpanded},
                    busy=adminBusy
                    )
                }
                "activation" -> Column(modifier=Modifier.fillMaxSize()) {
                    // An expired but revivable mailbox may have no recorded-address
                    // entry. Preserve that legitimate server-owned recovery path.
                    val permitted=if(adminActivationEvidenceReady)
                        adminOrdinaryDomainOptions.map{it.domain}.toSet()
                        else emptySet()
                    val historical=adminMailboxes.mapNotNull { box ->
                        AdminMailboxActivationPolicy.forMailbox(box,permitted)?.let {
                            box to it
                        }
                    }.distinctBy { it.first.address.lowercase() }
                    if(historical.isNotEmpty()) {
                        Text("历史邮箱可恢复 · "+historical.size+" 条",
                            modifier=Modifier.padding(horizontal=14.dp,vertical=4.dp),
                            style=MaterialTheme.typography.titleSmall)
                        Row(modifier=Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal=10.dp),
                            horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            historical.take(100).forEach { (mailbox,intent) ->
                                Card(modifier=Modifier.width(250.dp)) {
                                    Column(modifier=Modifier.padding(9.dp)) {
                                        Text(mailbox.address,maxLines=1)
                                        Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                                            TextButton(onClick={
                                                copyMailboxAddress(mailbox.address)
                                            }){Text("复制")}
                                            TextButton(enabled=!adminBusy,
                                                onClick={requestAdminMailboxActivation(intent)}) {
                                                Text("一键激活")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(modifier=Modifier.weight(1f)) {
                        AdminAddressRecords(
                            rows=adminRecordedAddresses,
                            search=adminRecordSearch,setSearch={adminRecordSearch=it},
                            source=adminRecordSourceFilter,setSource={adminRecordSourceFilter=it},
                            state=adminRecordStateFilter,setState={adminRecordStateFilter=it},
                            expanded=adminRecordFiltersExpanded,
                            onExpand={adminRecordFiltersExpanded=!adminRecordFiltersExpanded},
                            busy=adminBusy,allowedDomains=permitted,
                            activeMailboxes=adminMailboxes,
                            onActivate=::requestAdminMailboxActivation,
                            onOpenActive={
                                adminPane="mailboxes"
                                openNativeAdminMailbox(it)
                            },
                            onCopy=::copyMailboxAddress,activationOnly=true
                        )
                    }
                }
                "records" -> Column(modifier=Modifier.fillMaxSize()) {
                    AdminLedgerTabStrip(selected=adminLedgerTab,onSelect=::selectAdminLedgerTab)
                    if(adminActivationNotice.isNotBlank())
                        Text(adminActivationNotice,
                            modifier=Modifier.padding(horizontal=14.dp,vertical=3.dp),
                            style=MaterialTheme.typography.labelSmall)
                    Box(modifier=Modifier.weight(1f)) {
                        when(adminLedgerTab) {
                            "external" -> AdminExternalEmailLedger(
                                rows=adminExternalEmails,busy=adminBusy,
                                onSelect=::loadAdminExternalDetail,
                                recorded=if(adminActivationEvidenceReady)
                                    adminRecordedAddresses else emptyList(),
                                allowedDomains=if(adminActivationEvidenceReady)
                                    adminOrdinaryDomainOptions.map{it.domain}.toSet() else emptySet(),
                                activeMailboxes=adminMailboxes,
                                onCopy=::copyMailboxAddress,
                                onActivate=::requestAdminMailboxActivation)
                            "reserved" -> AdminAddressRecords(
                                rows=adminRecordedAddresses,
                                search=adminRecordSearch,setSearch={adminRecordSearch=it},
                                source=adminRecordSourceFilter,setSource={adminRecordSourceFilter=it},
                                state=adminRecordStateFilter,setState={adminRecordStateFilter=it},
                                expanded=adminRecordFiltersExpanded,
                                onExpand={adminRecordFiltersExpanded=!adminRecordFiltersExpanded},
                                busy=adminBusy,
                                allowedDomains=adminOrdinaryDomainOptions.map{it.domain}.toSet(),
                                activeMailboxes=adminMailboxes,
                                onActivate=::requestAdminMailboxActivation,
                                onCopy=::copyMailboxAddress,
                                onOpenActive={
                                    adminPane="mailboxes"
                                    openNativeAdminMailbox(it)
                                })
                            else -> AdminAccountRegistrations(
                                rows=adminRegisteredAccounts,admin=adminUsername,
                                search=adminRegistrationSearch,
                                setSearch={adminRegistrationSearch=it},
                                source=adminRegistrationSourceFilter,
                                setSource={adminRegistrationSourceFilter=it},
                                expanded=adminRegistrationFiltersExpanded,
                                onExpand={adminRegistrationFiltersExpanded=!adminRegistrationFiltersExpanded},
                                busy=adminBusy,onSelect={adminSelectedRegistration=it},
                                maxFetched=adminRegistrationFetchLimit,
                                onExpandHistory=::expandAdminRegistrationHistory,
                                recorded=if(adminActivationEvidenceReady)
                                    adminRecordedAddresses else emptyList(),
                                allowedDomains=if(adminActivationEvidenceReady)
                                    adminOrdinaryDomainOptions.map{it.domain}.toSet() else emptySet(),
                                activeMailboxes=adminMailboxes,
                                onCopy=::copyMailboxAddress,
                                onActivate=::requestAdminMailboxActivation)
                        }
                    }
                }
                "registration" -> NativeRegistrationControlContent()
                "users" -> AdminAccountRegistrations(
                    rows=adminRegisteredAccounts,
                    admin=adminUsername,
                    search=adminRegistrationSearch,setSearch={adminRegistrationSearch=it},
                    source=adminRegistrationSourceFilter,setSource={adminRegistrationSourceFilter=it},
                    expanded=adminRegistrationFiltersExpanded,
                    onExpand={adminRegistrationFiltersExpanded=!adminRegistrationFiltersExpanded},
                    busy=adminBusy,onSelect={adminSelectedRegistration=it},
                    maxFetched=adminRegistrationFetchLimit,
                    onExpandHistory=::expandAdminRegistrationHistory
                )
                else -> {
                    val state = adminSecurityState
                    Column(modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("管理员安全状态",style=MaterialTheme.typography.titleMedium)
            var passkeyExpanded by remember(adminUsername){mutableStateOf(false)}
            Card(modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)){
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Text("通行密钥 · Passkey",style=MaterialTheme.typography.titleMedium)
                    Text(adminPasskeyAvailability,style=MaterialTheme.typography.bodySmall)
                    Text(adminPasskeyEnrollmentNotice,style=MaterialTheme.typography.labelMedium)
                    TextButton(onClick={passkeyExpanded=!passkeyExpanded}){Text(if(passkeyExpanded)"收起通行密钥管理" else "管理通行密钥 ▾")}
                }
            }
            if(passkeyExpanded) {
                Card(modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp),
                    shape=RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        TextButton(enabled=!adminPasskeyProbeBusy&&!adminPasskeyBusy,
                            onClick={probeNativeAdminPasskeys(force=true)}) { Text("重新核验") }
                        TextButton(enabled=!adminPasskeyBusy&&!adminBusy,
                            onClick={openAdvancedAdminWebsite("https://inbox.kango99w.de/admin/#admin-screen=orbit-passkey-panel")}) {
                            Text("在系统浏览器管理 Orbit Hub 通行密钥")
                        }
                        TextButton(enabled=!adminPasskeyBusy&&!adminBusy&&!adminSystemCredentialBusy,
                            onClick=::openAdminCredentialProviderSettings){Text("打开系统凭证提供方设置")}
                        Text("服务器登记数量不是本机凭证可用性。网页与原生可使用不同通行密钥。",
                            style=MaterialTheme.typography.labelSmall)
                        Text("浏览器与原生管理员会话相互独立；浏览器登录不会自动授权此应用。",
                            style=MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if(passkeyExpanded) {
                OutlinedButton(enabled=adminPasskeyCapability?.registration==true&&!adminPasskeyBusy&&!adminBusy&&adminAuthenticated,
                    onClick={adminPasskeyReauthAction="register"},
                    modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp)) {
                    Text(if(adminPasskeyBusy)"正在登记通行密钥…" else
                        "为管理员账号创建通行密钥")
                }
                TextButton(enabled=adminPasskeyCapability?.registration==true&&!adminPasskeyBusy&&!adminBusy&&adminAuthenticated&&!adminPasskeyProbeBusy&&!adminSystemCredentialBusy,
                    onClick={adminPasskeyReauthAction="revoke"}) { Text("撤销全部通行密钥") }
                if(adminPasskeyCapability?.registration!=true)
                    Text("登记暂不可用：请重新核验原始签名与服务器能力；密码和 2FA 保持可用。",modifier=Modifier.padding(horizontal=14.dp),style=MaterialTheme.typography.bodySmall)
                if(adminPasskeyNotice.isNotBlank())
                    Text(adminPasskeyNotice,modifier=Modifier.padding(14.dp),
                        style=MaterialTheme.typography.bodySmall)
            }
                        if (state == null) Text("尚未取得安全中心数据；不会猜测配置。")
                        else {
                            Text("双重验证：" + if (state.totpEnabled) "已启用" else "未启用")
                            Text("剩余恢复码数量：${state.recoveryCodesRemaining}")
                            Text("可信设备数量：${state.trustedDevices.size}",
                                style=MaterialTheme.typography.titleMedium)
                            var devicesExpanded by remember(adminUsername){mutableStateOf(false)}
                            TextButton(onClick={devicesExpanded=!devicesExpanded}){Text(if(devicesExpanded)"收起可信设备" else "管理可信设备 ▾")}
                            if(devicesExpanded) state.trustedDevices.forEach { device ->
                                Card(modifier=Modifier.fillMaxWidth()) {
                                    Column(modifier=Modifier.padding(12.dp)) {
                                        Text(device.label.ifBlank{"未命名设备"})
                                        Text("有效期：" + formatNativeMessageTime(device.expiresAt),
                                            style=MaterialTheme.typography.labelSmall)
                                        OutlinedButton(enabled=!adminBusy,
                                            onClick={adminRevokeTrustedTarget=device}) {
                                            Text("撤销此设备")
                                        }
                                    }
                                }
                            }
                            Text("2FA 重置与恢复码重签暂未开放原生操作；撤销设备仍需原有独立验证。",
                                style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun NativeAdminContent() {
        if(confirmAdminFriendsEntry&&unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&activeSection==MailSection.ADMIN){
            val personalDevice=remember { nativeDeviceClient.currentId() }
            var bindingChanged by remember { mutableStateOf(false) }
            AlertDialog(onDismissRequest={confirmAdminFriendsEntry=false},
                title={Text("切换到个人好友身份？")},
                text={Text(when {
                    bindingChanged -> "设备授权已变更，请取消后重新核实个人身份。"
                    personalDevice==null -> "请先切换到普通账号并绑定签名设备，再打开好友中心。"
                    else -> "好友中心仅使用签名设备绑定的普通账号和已授权邮箱。切换后由服务器核验，管理员权限不能代替个人授权。"
                })},
                confirmButton={TextButton(enabled=personalDevice!=null&&!bindingChanged&&!adminBusy&&!adminPasskeyBusy&&!adminSystemCredentialBusy,onClick={
                    if(!samePersonalBinding(personalDevice,nativeDeviceClient.currentId())){
                        bindingChanged=true
                        return@TextButton
                    }
                    confirmAdminFriendsEntry=false
                    if(unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&!adminBusy&&!adminPasskeyBusy&&!adminSystemCredentialBusy){
                        switchWorkspace(MailWorkspace.ORDINARY)
                        if(samePersonalBinding(personalDevice,nativeDeviceClient.currentId())) openAccountOverview(friendsFirst=true)
                    }
                }){Text("切换并打开好友中心")}},
                dismissButton={TextButton(onClick={confirmAdminFriendsEntry=false}){Text("取消")}})
        }
        if(showInternalMail&&unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&activeSection==MailSection.ADMIN){
            val epoch=remember{nativeAdminClient.requestEpoch()}
            val owner=remember{adminUsername}
            InternalMailPanel(load={path,body->nativeAdminClient.post(path,body,epoch)},
                stillAuthorized={showInternalMail&&unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&activeSection==MailSection.ADMIN&&owner==adminUsername&&epoch==nativeAdminClient.requestEpoch()},
                onDismiss={showInternalMail=false},onUnauthorized={showInternalMail=false;lock()},onOpenFriends={confirmAdminFriendsEntry=true},onCreateMailbox={
                    if(unlocked&&adminAuthenticated&&!adminBusy&&workspace==MailWorkspace.ADMIN){
                        showInternalMail=false;adminCreateLocal="";adminCreateFailure="";adminCreatePrivate=true
                        adminCreateDomain=adminPrivateDomainOptions.firstOrNull()?.domain.orEmpty();adminCreateDomainQuery="";adminCreateDomainExpanded=false
                        openNativeAdminCreateDialog()
                    }
                })
        }
        if(showAdminMailSearch && unlocked && adminAuthenticated && workspace==MailWorkspace.ADMIN && activeSection==MailSection.ADMIN){
            val epoch=remember{nativeAdminClient.requestEpoch()}
            val owner=remember{adminUsername}
            AdminMailSearchDialog(
                load={query,realm->nativeAdminClient.post("/api/admin/mail-search",JSONObject().put("query",query).put("realm",realm),epoch)},
                stillAuthorized={showAdminMailSearch&&unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&activeSection==MailSection.ADMIN&&owner==adminUsername&&epoch==nativeAdminClient.requestEpoch()},
                onDismiss={showAdminMailSearch=false},onUnauthorized={showAdminMailSearch=false;lock()},
                formatTime={formatNativeMessageTime(it)},
                onOpen={item->
                    if(showAdminMailSearch&&unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&activeSection==MailSection.ADMIN&&owner==adminUsername&&epoch==nativeAdminClient.requestEpoch()&&!adminBusy&&!adminInboxLoading){
                        val box=adminMailboxes.firstOrNull{it.id==item.mailboxId&&it.privateMailbox==(item.realm=="private")&&it.status=="active"&&(it.privateMailbox||it.expiresAt>System.currentTimeMillis())}
                        if(box==null)false else {showAdminMailSearch=false;adminPane="mailboxes";adminSearchQuery="";openNativeAdminMailbox(box,item.id);true}
                    }else false
                })
        }
        if(showAdminVerificationCenter && unlocked && adminAuthenticated && workspace==MailWorkspace.ADMIN && activeSection==MailSection.ADMIN) {
            val epoch=androidx.compose.runtime.remember { nativeAdminClient.requestEpoch() }
            AdminVerificationCenterDialog(
                load={nativeAdminClient.get("/api/admin/verification-center",epoch)},
                stillAuthorized={showAdminVerificationCenter && unlocked && adminAuthenticated &&
                    workspace==MailWorkspace.ADMIN && activeSection==MailSection.ADMIN &&
                    epoch==nativeAdminClient.requestEpoch()},
                onUnauthorized={showAdminVerificationCenter=false;lock()},
                onDismiss={showAdminVerificationCenter=false},
                onCopy={code->
                    if(SensitiveMailClipboard.copy(this@MainActivity,ClipData.newPlainText(MailCodeCandidate.clipboardLabel(),code)))
                        message=MailCodeCandidate.copiedNotice()
                },
                formatTime={formatNativeMessageTime(it)}
            )
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("管理员邮箱",style=MaterialTheme.typography.titleMedium)
                    Text(if(adminAuthenticated)
                        "已验证 · "+adminUsername.ifBlank{"管理员"}
                        else "独立管理员登录 · "+BuildConfig.VERSION_NAME,
                        modifier=Modifier.clickable(enabled=adminAuthenticated) {
                            openAdminNativePane("users")
                        },maxLines=1,
                        style=MaterialTheme.typography.labelSmall,
                        color=MaterialTheme.colorScheme.primary)
                }
                if(adminAuthenticated) {
                    TextButton(enabled=!adminBusy,onClick=::refreshNativeAdmin) {
                        Text("刷新")
                    }
                    Box {
                        TextButton(enabled=!adminBusy,
                            onClick={adminQuickMenuOpen=true}){Text("更多 ▾")}
                        DropdownMenu(expanded=adminQuickMenuOpen,
                            onDismissRequest={adminQuickMenuOpen=false}) {
                            DropdownMenuItem(text={Text("跨邮箱搜索")},onClick={adminQuickMenuOpen=false;showAdminMailSearch=true})
                            DropdownMenuItem(text={Text("内部邮件 · 自有域名")},onClick={adminQuickMenuOpen=false;showInternalMail=true})
                            DropdownMenuItem(text={Text("好友中心 · 个人身份")},onClick={adminQuickMenuOpen=false;confirmAdminFriendsEntry=true})
                            DropdownMenuItem(text={Text("验证码中心")},
                                onClick={adminQuickMenuOpen=false;showAdminVerificationCenter=true})
                            DropdownMenuItem(text={Text("邮箱使用记录")},
                                onClick={adminQuickMenuOpen=false;openAdminNativePane("records")})
                            DropdownMenuItem(text={Text("一键激活邮箱")},
                                onClick={adminQuickMenuOpen=false;openAdminNativePane("activation")})
                            DropdownMenuItem(text={Text("域名健康与库存")},
                                onClick={adminQuickMenuOpen=false;openAdminNativePane("domains")})
                            DropdownMenuItem(text={Text("用户与登记详情")},
                                onClick={adminQuickMenuOpen=false;openAdminNativePane("users")})
                            DropdownMenuItem(text={Text("Orbit Hub 通行密钥 / 安全中心")},
                                onClick={adminQuickMenuOpen=false;openAdminNativePane("security")})
                            DropdownMenuItem(text={Text("新用户注册规则")},
                                onClick={adminQuickMenuOpen=false;openAdminNativePane("registration")})
                            DropdownMenuItem(text={Text("退出管理员")},
                                onClick={adminQuickMenuOpen=false;logoutNativeAdmin()})
                        }
                    }
                }
            }
            HorizontalDivider()
            if(adminAuthenticated && adminPane=="mailboxes" && adminSelectedMailbox==null) {
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Surface(Modifier.weight(1f),shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                        Column(Modifier.padding(horizontal=12.dp,vertical=8.dp)){
                            Text("外部邮件",style=MaterialTheme.typography.titleSmall,maxLines=1)
                            Text("真实收信",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Button(enabled=!adminBusy,onClick={showInternalMail=true},modifier=Modifier.weight(1f)){
                        Icon(painterResource(R.drawable.ic_mail),contentDescription=null,modifier=Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("内部邮件",maxLines=1)
                    }
                }
                Box(Modifier.fillMaxWidth().padding(horizontal=12.dp)){
                    OrbitSectionHeader("管理快捷入口",adminQuickActionsExpanded,{adminQuickActionsExpanded=!adminQuickActionsExpanded})
                }
                if(adminQuickActionsExpanded) Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled=!adminBusy,onClick={openAdminNativePane("security")},modifier=Modifier.weight(1f)) { Text("通行密钥") }
                    OutlinedButton(enabled=!adminBusy,onClick={openAdminNativePane("registration")},modifier=Modifier.weight(1f)) { Text("注册控制") }
                }
            }
            if(adminAuthenticated && adminMailboxListLoading)
                LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
            if(adminAuthenticated && adminMutationNotice.isNotBlank()) {
                Row(Modifier.fillMaxWidth().padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(adminMutationNotice,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                    TextButton(onClick={adminMutationNotice=""}){Text("关闭")}
                }
            }
            if (adminError.isNotBlank()) {
                Text(adminError.take(240),
                    modifier=Modifier.fillMaxWidth().padding(14.dp),
                    color=MaterialTheme.colorScheme.error,
                    style=MaterialTheme.typography.bodySmall)
            }
            if (!adminAuthenticated) {
                Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if(adminLoginVerificationPending) "正在确认管理员会话…"
                        else if (adminTotpRequired) "验证管理员 2FA"
                        else "管理员原生登录",
                        style=MaterialTheme.typography.titleLarge)
                    if(adminLoginVerificationPending)
                        LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                    Text("这里直接请求管理员专用 API，不打开网站。普通账号密码和原生设备授权不能用作管理员登录。",
                        style=MaterialTheme.typography.bodyMedium)
                    if(adminLoginVerificationPending) {
                        Text("密码/2FA 已由服务器接受，正在验证会话。"+
                            "不会在邮件列表加载期间重复要求登录。")
                    } else if(adminSessionUnknown) {
                        Text("无法确认会话；不会误判为已退出，也不会绕过管理员认证。")
                        OutlinedButton(enabled=!adminBusy,onClick=::refreshNativeAdmin) {
                            Text("重新验证当前会话")
                        }
                        TextButton(enabled=!adminBusy,onClick={
                            adminSessionUnknown=false
                            adminError=""
                        }) { Text("使用账号密码重新登录") }
                    } else if (adminTotpRequired) {
                        OutlinedTextField(
                            value=adminTotpCode,
                            onValueChange={adminTotpCode=it.filter(Char::isDigit).take(6)},
                            label={Text("管理员动态验证码")},
                            singleLine=true,modifier=Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(checked=adminTrustThisDevice,
                                onCheckedChange={adminTrustThisDevice=it},enabled=!adminBusy)
                            Text("信任此私人设备（可选）",style=MaterialTheme.typography.bodySmall)
                        }
                        if(adminTrustThisDevice){
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                listOf(7,30).forEach{days->FilterChip(selected=adminTrustDays==days,onClick={adminTrustDays=days},enabled=!adminBusy,label={Text("${days}天")})}
                            }
                            Text("下次密码登录可在有效期内免输动态码；敏感操作仍需原有验证。",style=MaterialTheme.typography.labelSmall)
                        }
                        Button(
                            enabled=!adminBusy && adminTotpCode.length==6,
                            onClick=::submitAdminNativeTotp,
                            modifier=Modifier.fillMaxWidth()
                        ) { Text(if (adminBusy) "正在验证…" else "验证并进入管理中心") }
                        TextButton(onClick={
                            adminTotpRequired=false
                            adminTotpCode=""
                            adminTrustThisDevice=false;adminTrustDays=7
                            adminError=""
                        }) { Text("返回管理员密码登录") }
                    } else {
                        OutlinedTextField(
                            value=adminSignInUsername,
                            onValueChange={adminSignInUsername=it.take(32)},
                            label={Text("管理员用户名")},
                            singleLine=true,modifier=Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value=adminSignInPassword,
                            onValueChange={adminSignInPassword=it.take(128)},
                            label={Text("管理员密码")},
                            visualTransformation=PasswordVisualTransformation(),
                            singleLine=true,modifier=Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(checked=adminRememberSystemPassword,
                                onCheckedChange={adminRememberSystemPassword=it},
                                enabled=!adminBusy&&!adminSystemCredentialBusy)
                            Text("成功登录后询问是否保存到 Android 系统密码管理器",
                                style=MaterialTheme.typography.bodySmall)
                        }
                        Button(enabled=!adminBusy && !adminPasskeyBusy && !adminSystemCredentialBusy && adminSignInPassword.isNotBlank(),
                            onClick=::submitAdminNativeLogin,
                            modifier=Modifier.fillMaxWidth()) {
                            Text(if (adminBusy) "正在验证…" else "原生管理员登录")
                        }
                        OutlinedButton(enabled=!adminBusy&&!adminSystemCredentialBusy&&!adminPasskeyBusy,
                            onClick=::chooseAdminSystemCredential,
                            modifier=Modifier.fillMaxWidth()) {
                            Text("使用 Android 系统保存的登录凭据")
                        }
                        TextButton(enabled=!adminBusy,onClick=::refreshNativeAdmin) {
                            Text("检测当前已登录的管理员会话")
                        }
                    }
                    if(!adminTotpRequired && adminPasskeyCapability?.signIn!=true) {
                        Text("通行密钥 · "+adminPasskeyAvailability,
                            style=MaterialTheme.typography.bodySmall)
                        TextButton(enabled=!adminPasskeyProbeBusy&&!adminPasskeyBusy,
                            onClick={probeNativeAdminPasskeys(force=true)}) { Text("重新检测通行密钥") }
                    }
                    if(!adminTotpRequired)
                        OutlinedButton(
                            enabled=adminPasskeyCapability?.signIn==true&&!adminSessionUnknown&&!adminPasskeyBusy&&!adminBusy&&!adminSystemCredentialBusy,
                            onClick={beginNativeAdminPasskey(false)},
                            modifier=Modifier.fillMaxWidth()) {
                            Text(if(adminPasskeyBusy)"正在通过系统通行密钥验证…" else
                                "使用通行密钥免密码登录")
                        }
                    if(!adminTotpRequired && !adminSessionUnknown) {
                        OutlinedButton(enabled=!adminPasskeyBusy&&!adminBusy&&!adminSystemCredentialBusy,
                            onClick={openAdvancedAdminWebsite("https://inbox.kango99w.de/admin/")},
                            modifier=Modifier.fillMaxWidth()) {
                            Text("使用系统浏览器登录")
                        }
                        TextButton(enabled=!adminBusy&&!adminPasskeyBusy&&!adminSystemCredentialBusy,
                            onClick=::openAdminCredentialProviderSettings){Text("系统凭证提供方设置")}
                        Text("系统通行密钥不可用时可在官方网页继续；网页会话不会自动迁入 App。",
                            style=MaterialTheme.typography.bodySmall)
                    }
                    if(adminPasskeyNotice.isNotBlank())
                        Text(adminPasskeyNotice,style=MaterialTheme.typography.bodySmall)
                    if(adminCredentialNotice.isNotBlank())
                        Text(adminCredentialNotice,style=MaterialTheme.typography.bodySmall)
                    Text("管理员邮箱与管理功能在 Android 原生界面执行。" +
                        "系统密码凭据仍由原管理员 API 验证，不等于 Passkey。",
                        style=MaterialTheme.typography.bodySmall)
                }
                return@Column
            }
            // Administrator modules belong to the role-specific bottom bar.
            HorizontalDivider()
            if (adminPane != "mailboxes") {
                NativeAdminManagementContent()
                return@Column
            }
            val selected = adminSelectedMailbox
            val detail = adminSelectedMessage
            if (selected != null) {
                val triageOwner=adminUsername.takeIf{PrivateMailDraftStore.validOwner(it)}
                val triageEpoch=remember(triageOwner){adminTriageStore.epoch()}
                var triage by remember(triageOwner,triageEpoch){mutableStateOf<AdminMailTriage?>(null)}
                var triageBusy by remember(triageOwner,triageEpoch){mutableStateOf(false)}
                var triageNotice by remember(triageOwner,triageEpoch){mutableStateOf("")}
                var spamFolder by remember(selected.id,triageOwner){mutableStateOf(false)}
                var showBlocked by remember(triageOwner){mutableStateOf(false)}
                val triageScope=rememberCoroutineScope()
                fun stillTriageOwner()=triageOwner!=null&&unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&
                    activeSection==MailSection.ADMIN&&adminUsername==triageOwner&&adminTriageStore.epoch()==triageEpoch
                var triageRevision by remember(triageOwner,triageEpoch){mutableStateOf<Long?>(null)}
                var triageMode by remember(triageOwner,triageEpoch){mutableStateOf("readonly")}
                var triageReload by remember(triageOwner,triageEpoch){mutableStateOf(0)}
                var importRules by remember(triageOwner,triageEpoch){mutableStateOf<AdminMailTriage?>(null)}
                var confirmImportRules by remember(triageOwner,triageEpoch){mutableStateOf(false)}
                LaunchedEffect(triageOwner,triageEpoch,selected.id,triageReload){
                    triageBusy=true;triageMode="readonly";triageRevision=null;importRules=null
                    val owner=triageOwner
                    if(owner==null){triage=null;triageBusy=false;return@LaunchedEffect}
                    val epoch=nativeAdminClient.requestEpoch()
                    val pair=withContext(Dispatchers.IO){
                        adminTriageStore.load(owner,triageEpoch) to nativeAdminClient.get(AdminMailTriageRemote.PATH,epoch)
                    }
                    if(!stillTriageOwner()||epoch!=nativeAdminClient.requestEpoch()){triage=null;triageBusy=false;return@LaunchedEffect}
                    val remote=AdminMailTriageRemote.parse(pair.second,owner)
                    if(remote!=null){
                        triage=remote.rules;triageRevision=remote.revision;triageMode="remote"
                        importRules=pair.first?.takeIf{remote.revision==0L&&it!=AdminMailTriage()}
                        triageNotice=if(importRules!=null)"服务器暂无规则。旧本机规则仍保留，可在黑名单中确认导入。" else "已读取服务器邮件规则。"
                    }else{
                        triage=pair.first
                        triageMode=if(pair.second.status==404&&pair.first!=null)"local" else "readonly"
                        triageNotice=if(triageMode=="local")"后端尚不支持同步；当前规则仅保存于本机。" else "服务器规则未核验；暂显示本机历史规则（只读），请重试。"
                        if(triage==null)spamFolder=false
                    }
                    triageBusy=false
                }
                fun changeTriage(next:AdminMailTriage?) {
                    val owner=triageOwner?:return
                    val before=triage?:return
                    if(next==null){triageNotice="规则无效或已达到上限。";return}
                    if(triageBusy||!stillTriageOwner())return
                    val mode=triageMode
                    val revision=triageRevision
                    if(mode=="readonly"){triageNotice="未核验服务器规则，暂不允许修改。";return}
                    val epoch=nativeAdminClient.requestEpoch()
                    triageBusy=true
                    triageScope.launch{
                        if(mode=="remote"&&revision!=null){
                            val reply=withContext(Dispatchers.IO){
                                nativeAdminClient.post(AdminMailTriageRemote.PATH,AdminMailTriageRemote.payload(owner,revision,next),epoch)
                            }
                            if(stillTriageOwner()&&epoch==nativeAdminClient.requestEpoch()){
                                val result=AdminMailTriageRemote.parse(reply,owner)
                                if(result!=null&&result.revision==revision+1&&result.rules==next){
                                    triage=result.rules;triageRevision=result.revision;importRules=null
                                    triageNotice="服务器已确认保存规则，可在其他已同步设备读取。"
                                }else{
                                    triageMode="readonly";triageRevision=null
                                    triageNotice=if(reply.status==409)"服务器规则版本或账号已变化；请刷新后重新修改。" else "服务器未确认保存；请刷新核对，不自动覆盖。"
                                }
                                triageBusy=false
                            }
                        }else if(mode=="local"){
                            val saved=withContext(Dispatchers.IO){adminTriageStore.save(owner,triageEpoch,next,before)}
                            if(stillTriageOwner()){
                                if(saved){triage=next;triageNotice="已保存本机规则，尚未同步服务器。"}
                                else triageNotice="本机保存失败；请重新进入邮箱核验。"
                                triageBusy=false
                            }
                        }else triageBusy=false
                    }
                }
                if(confirmImportRules&&importRules!=null&&triageRevision==0L&&stillTriageOwner())AlertDialog(
                    onDismissRequest={confirmImportRules=false},title={Text("导入旧本机邮件规则？")},
                    text={Text("仅在服务器尚未建立规则时导入。会保存发件人黑名单及垃圾邮件标记；不删除邮件。旧本机记录保留。")},
                    confirmButton={TextButton(enabled=!triageBusy,onClick={confirmImportRules=false;changeTriage(importRules)}){Text("确认导入")}},
                    dismissButton={TextButton(onClick={confirmImportRules=false}){Text("取消")}})
                if(showBlocked&&stillTriageOwner()) AlertDialog(onDismissRequest={showBlocked=false},
                    title={Text("已拉黑发件人")},
                    text={Column(Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Text(if(triageMode=="remote")"服务器保存的分类规则；不拒收、不删除邮件。" else "本机规则或历史快照；尚未确认服务端同步。",style=MaterialTheme.typography.bodySmall)
                        TextButton(enabled=!triageBusy,onClick={triageReload++}){Text("刷新服务器规则")}
                        if(importRules!=null&&triageRevision==0L)TextButton(enabled=!triageBusy,onClick={confirmImportRules=true;showBlocked=false}){Text("导入旧本机规则")}
                        val blocked=triage?.blocked.orEmpty()
                        if(blocked.isEmpty())Text("暂无已拉黑发件人")
                        blocked.sorted().forEach{address->
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Text(address,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                                TextButton(enabled=!triageBusy&&triageMode!="readonly",onClick={changeTriage(triage?.block(address,false))}){Text("解除")}
                            }
                        }
                    }},
                    confirmButton={TextButton(onClick={showBlocked=false}){Text("完成")}})
                OrbitSelectedMailboxBar(
                    address = selected.address,
                    description = if (selected.privateMailbox) "管理员固定邮箱" else "管理员临时邮箱",
                    inReader = adminSelectedMessageId != null, busy = adminBusy,
                    onBack = {
                        if (adminSelectedMessageId != null) {
                            adminGeneration.incrementAndGet()
                            adminMessageLoading = false
                            adminSelectedMessageId = null
                            adminSelectedMessage = null
                        } else {
                            adminSelectedMailbox = null
                            adminMessages = emptyList()
                        }
                        adminError = ""
                    },
                    onCopy = { copyMailboxAddress(selected.address) },
                    maintenanceLabel = if (selected.privateMailbox) {
                        if (selected.starred) "取消标星" else "标星邮箱"
                    } else "续期30分钟",
                    onMaintain = { updateNativeAdminMailbox(selected, if (selected.privateMailbox) "star" else "renew") },
                    onDeleteMailbox = {
                        adminDeleteError = ""
                        adminDeleteTarget = selected
                    }
                )
                HorizontalDivider()
                if (detail != null && adminSelectedMessageId == detail.id) {
                    Column(modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(18.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        OrbitMessageHeading(detail.subject, detail.sender, detail.recipient, formatNativeMessageTime(detail.time))
                        val contactOwner=privateDraftScope()
                        var confirmDeleteMessage by remember(selected.id,detail.id){mutableStateOf(false)}
                        var quickAction by remember(selected.id, detail.id, contactOwner) { mutableStateOf("") }
                        val replySeed = remember(detail.id, detail.sender, detail.subject) {
                            PrivateMailQuickAction.reply(detail.sender, detail.subject)
                        }
                        val forwardSeed = remember(detail.id, detail.sender, detail.subject, detail.text, detail.htmlText) {
                            PrivateMailQuickAction.forward(detail.sender, detail.subject, detail.text.ifBlank { detail.htmlText })
                        }
                        OrbitReaderActionStrip(
                            busy = privateMailBusy,
                            onReply = if (contactOwner != null && replySeed != null) {{ quickAction = "reply" }} else null,
                            onForward = if (contactOwner != null && forwardSeed != null) {{ quickAction = "forward" }} else null,
                            onConnect = if (contactOwner == null && adminAuthenticated) {{ openSection(MailSection.PRIVATE) }} else null,
                            onDelete = {
                                TextButton(enabled = !adminBusy, onClick = { confirmDeleteMessage = true }) {
                                    Text("删除邮件", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        )
                        val seed = if (quickAction == "reply") replySeed else if (quickAction == "forward") forwardSeed else null
                        if(seed!=null && contactOwner!=null)AlertDialog(onDismissRequest={quickAction=""},title={Text(if(quickAction=="reply")"撰写回复？" else "转发纯文本？")},
                            text={Text(if(quickAction=="reply")"仅预填邮件发件人（不是已核验的 Reply-To）：${seed.to}。将使用独立私人发信身份，请核对地址及发件身份。"
                                else "仅预填可读正文及主题，不携带附件、HTML 或原邮件授权；需手动选择收件人，并检查正文是否包含私密信息。")},
                            confirmButton={TextButton(onClick={quickAction="";openPrivateQuickCompose(seed,contactOwner)}){Text("继续写信")}},
                            dismissButton={TextButton(onClick={quickAction=""}){Text("取消")}})
                        if(confirmDeleteMessage)AlertDialog(onDismissRequest={confirmDeleteMessage=false},title={Text("永久删除此邮件？")},
                            text={Text("仅删除当前邮箱内这封邮件及关联附件（如有），不会删除邮箱或账号。此操作不可撤销。")},
                            confirmButton={TextButton(enabled=!adminBusy,onClick={confirmDeleteMessage=false;deleteNativeAdminMessage(selected,detail)}){Text("确认删除")}},
                            dismissButton={TextButton(onClick={confirmDeleteMessage=false}){Text("取消")}})
                        var detailActions by remember(selected.id,detail.id){mutableStateOf(false)}
                        OrbitSectionHeader("更多邮件操作",detailActions,{detailActions=!detailActions},subtitle="垃圾邮件、黑名单、联系人")
                        if(detailActions){
                        val senderContact=PrivateContactPolicy.fromSender(detail.sender)
                        val rules=triage
                        if(rules!=null&&stillTriageOwner()){
                            val manualSpam=AdminMailTriage.key(selected.id,detail.id)?.let{it in rules.spam}==true
                            val blockedSender=senderContact?.email?.let{it in rules.blocked}==true
                            var confirmBlock by remember(detail.id){mutableStateOf(false)}
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())){
                                TextButton(enabled=!triageBusy&&triageMode!="readonly",onClick={changeTriage(rules.mark(selected.id,detail.id,!manualSpam))}){
                                    Text(if(manualSpam)"移除垃圾标记" else "标记垃圾邮件")
                                }
                                if(senderContact!=null)TextButton(enabled=!triageBusy&&triageMode!="readonly",onClick={if(blockedSender)changeTriage(rules.block(detail.sender,false))else confirmBlock=true}){
                                    Text(if(blockedSender)"解除拉黑" else "拉黑发件人")
                                }
                            }
                            if(blockedSender)Text("该发件人已拉黑，邮件归入垃圾邮件分类。",style=MaterialTheme.typography.labelSmall)
                            if(confirmBlock)AlertDialog(onDismissRequest={confirmBlock=false},title={Text("拉黑此发件人？")},
                                text={Text("仅将该地址的邮件移至垃圾分类，不删除邮件或阻断收信。可以随时解除。")},
                                confirmButton={TextButton(onClick={confirmBlock=false;changeTriage(rules.block(detail.sender,true))}){Text("拉黑")}},
                                dismissButton={TextButton(onClick={confirmBlock=false}){Text("取消")}})
                        }
                        if(triageNotice.isNotBlank())Text(triageNotice,style=MaterialTheme.typography.labelSmall)
                        var saveSender by androidx.compose.runtime.remember(detail.id,contactOwner){mutableStateOf(false)}
                        if(senderContact!=null && contactOwner!=null) {
                            TextButton(onClick={saveSender=true}){Text("添加发件人为联系人")}
                            if(saveSender)PrivateContactsDialog(contactOwner,privateContactsStore,
                                stillAuthorized={privateDraftScope()==contactOwner},onDismiss={saveSender=false},
                                onPick={},initialContact=senderContact,allowPick=false)
                        }
                        }
                        HorizontalDivider()
                        val codeCandidate = androidx.compose.runtime.remember(detail.possibleCode, detail.subject, detail.text, detail.htmlText) {
                            MailCodeCandidate.find(detail.possibleCode, detail.subject, detail.text.ifBlank { detail.htmlText })
                        }
                        if (codeCandidate != null)
                            Card(modifier=Modifier.fillMaxWidth()) {
                                Column(modifier=Modifier.padding(14.dp)) {
                                    Text(MailCodeCandidate.label(codeCandidate),style=MaterialTheme.typography.labelSmall)
                                    SelectionContainer {
                                        Text(codeCandidate.value,
                                            style=MaterialTheme.typography.headlineMedium)
                                    }
                                    TextButton(onClick = {
                                        if (SensitiveMailClipboard.copy(this@MainActivity, ClipData.newPlainText(MailCodeCandidate.clipboardLabel(), codeCandidate.value))) {
                                message = MailCodeCandidate.copiedNotice()
                            }
                                    }) { Text(MailCodeCandidate.copyAction()) }
                                }
                            }
                        NativeMailReadingContent(
                            messageKey="admin:"+selected.id+":"+detail.id,
                            plainText=detail.text.ifBlank{detail.htmlText},
                            htmlBody=detail.htmlBody,
                            safeLinks=detail.safeLinks,
                            possibleCode=codeCandidate?.value.orEmpty()
                        )
                        NativeAdminMailQrPanel(selected,detail)
                        var organiseExpanded by remember(selected.id,detail.id){mutableStateOf(false)}
                        OrbitSectionHeader("邮件归纳",organiseExpanded,{organiseExpanded=!organiseExpanded},
                            subtitle=detail.intent?.platform?.takeIf { it.isNotBlank() })
                        if(organiseExpanded){
                        detail.intent?.let { Text("自动识别："+it.label(),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary) }
                        if(detail.categoryOverride.isNotBlank()) Text("人工分类："+AdminNativeModels.categories[detail.categoryOverride].orEmpty(),style=MaterialTheme.typography.labelSmall)
                        if(selected.privateMailbox) {
                            var categoryMenu by remember(detail.id){mutableStateOf(false)}
                            var categoryNotice by remember(detail.id){mutableStateOf("")}
                            Box {
                                TextButton(enabled=!adminBusy,onClick={categoryMenu=true}){Text("选择邮件分类 ▾")}
                                DropdownMenu(expanded=categoryMenu,onDismissRequest={categoryMenu=false}) {
                                    (listOf("" to "恢复自动分类")+AdminNativeModels.categories.toList()).forEach{(key,label)->
                                        DropdownMenuItem(text={Text(label)},onClick={categoryMenu=false;changeAdminMailCategory(selected,detail,key){categoryNotice=it}})
                                    }
                                }
                            }
                            if(categoryNotice.isNotBlank())Text(categoryNotice,style=MaterialTheme.typography.labelSmall)
                        }
                        NativePrivateMailRegistration(selected,detail)
                        }
                    }
                } else if (adminSelectedMessageId != null) {
                    Column(modifier=Modifier.padding(20.dp)) {
                        if (adminMessageLoading)
                            LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                        Text(if (adminMessageLoading) "正在读取管理员邮件…" else "邮件暂不可读取",
                            style=MaterialTheme.typography.titleMedium)
                        if (!adminMessageLoading) TextButton(onClick={
                            adminGeneration.incrementAndGet()
                            adminSelectedMessageId=null
                            adminSelectedMessage=null
                        }) { Text("返回邮件列表") }
                    }
                } else {
                    val query=adminSearchQuery.trim()
                    var adminSearchExpanded by remember(selected.id,selected.privateMailbox) { mutableStateOf(false) }
                    var unreadOnly by androidx.compose.runtime.remember(selected.id) { mutableStateOf(false) }
                    var compactAdminInbox by remember(selected.id) { mutableStateOf(true) }
                    var platform by remember(selected.id) { mutableStateOf("") }
                    val platforms=remember(adminMessages) { adminMessages.mapNotNull { it.intent?.platform?.takeIf(String::isNotBlank) }.distinct().sorted() }
                    val folderMail = remember(adminMessages, triage, spamFolder, selected.id) {
                        adminMessages.filter { (triage?.isSpam(selected.id, it.id, it.sender) == true) == spamFolder }
                    }
                    val spamCount = if (spamFolder) folderMail.size else adminMessages.size - folderMail.size
                    val messages = remember(folderMail, query, unreadOnly, platform) {
                        folderMail.filter { (platform.isBlank() || it.intent?.platform == platform) && (!unreadOnly || !it.read) &&
                            (NativeInboxFilter.matches(it.sender, it.subject, query, false) ||
                                (!query.startsWith("from:",true) && !query.startsWith("subject:",true) && (it.intent?.platform?.contains(query,ignoreCase=true)==true || it.intent?.purpose?.contains(query,ignoreCase=true)==true))) }
                    }
                    var picked by remember(selected.id,selected.privateMailbox,triageOwner,query,unreadOnly,platform,spamFolder){mutableStateOf(emptySet<String>())}
                    var confirmBatch by remember(selected.id,selected.privateMailbox,triageOwner,query,unreadOnly,platform,spamFolder){mutableStateOf(false)}
                    var selecting by remember(selected.id,selected.privateMailbox,triageOwner,query,unreadOnly,platform,spamFolder){mutableStateOf(false)}
                    val visibleIds=messages.map{it.id}.toSet()
                    val currentPicked=picked.intersect(visibleIds)
                    val canSelect=adminAuthenticated&&adminMessagesLoaded&&!adminInboxLoading&&!adminBusy
                    val selectionActive=selecting||currentPicked.isNotEmpty()
                    BackHandler(enabled=selectionActive||adminSearchExpanded){
                        if(selectionActive){picked=emptySet();selecting=false;confirmBatch=false}
                        else{adminSearchExpanded=false;adminSearchQuery=""}
                    }
                    if (selectionActive) {
                        OrbitBatchBar(currentPicked.size, canSelect,
                            onSelectAll = { picked = visibleIds },
                            onInvert = { picked = visibleIds - currentPicked },
                            onCancel = { picked = emptySet(); selecting = false; confirmBatch = false },
                            onDelete = { confirmBatch = true })
                        if(currentPicked.size>50)Text("单次最多删除50封，请缩小选择。",Modifier.padding(horizontal=12.dp))
                    }
                    if(confirmBatch&&currentPicked.isNotEmpty())AlertDialog(onDismissRequest={confirmBatch=false},title={Text("永久删除所选邮件？")},
                        text={Text("仅删除当前邮箱内选中的 ${currentPicked.size} 封邮件，不删除邮箱。不可撤销；失败即停止。")},
                        confirmButton={TextButton(enabled=canSelect&&currentPicked.size<=50,onClick={val target=currentPicked;confirmBatch=false;picked=emptySet();selecting=false;deleteNativeAdminBatch(selected,target)}){Text("确认删除")}},
                        dismissButton={TextButton(onClick={confirmBatch=false}){Text("取消")}})
                    var sourceFiltersExpanded by remember(selected.id){mutableStateOf(false)}
                    if (!selectionActive) {
                        val hasTriage = triage != null && stillTriageOwner()
                        OrbitAdminFolderBar(
                            spam = spamFolder,
                            inboxCount = (adminMessages.size - spamCount).takeIf { adminMessagesLoaded },
                            spamCount = spamCount.takeIf { adminMessagesLoaded && hasTriage },
                            unreadInFolder = folderMail.count { !it.read }.takeIf { adminMessagesLoaded },
                            onFolder = if (hasTriage) {{ spamFolder = it }} else null,
                            onBlacklist = { showBlocked = true },
                            refreshing = adminBusy || adminInboxLoading,
                            onSync = { openNativeAdminMailbox(selected) },
                            onSelect = if (canSelect && messages.isNotEmpty()) {{ selecting = true }} else null
                        )
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),
                            verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick={if(adminSearchExpanded){adminSearchExpanded=false;adminSearchQuery=""}else adminSearchExpanded=true}){
                                Text(if(adminSearchExpanded) "返回列表" else if(query.isBlank()) "搜索邮件" else "搜索 · "+query.take(16))
                            }
                            if(query.isNotBlank())TextButton(onClick={adminSearchQuery=""}){Text("清除")}
                            FilterChip(selected=unreadOnly,onClick={unreadOnly=!unreadOnly},label={Text("未读")})
                            var listOptions by remember(selected.id) { mutableStateOf(false) }
                            Box {
                                TextButton(onClick={listOptions=true}){Text("显示")}
                                DropdownMenu(expanded=listOptions,onDismissRequest={listOptions=false}){
                                    DropdownMenuItem(text={Text(if(compactAdminInbox)"舒展列表" else "紧凑列表")},
                                        onClick={listOptions=false;compactAdminInbox=!compactAdminInbox})
                                }
                            }
                            if (platforms.isNotEmpty()) TextButton(onClick={sourceFiltersExpanded=!sourceFiltersExpanded}){
                                Text(if(sourceFiltersExpanded)"收起来源" else "来源 · "+platform.ifBlank{"全部"})
                            }
                        }
                        if (triageNotice.isNotBlank() && (triageMode != "remote" || importRules != null)) {
                            Text(triageNotice, Modifier.padding(horizontal=12.dp), style=MaterialTheme.typography.labelSmall)
                        }
                    }
                    if(!selectionActive && (adminSearchExpanded || query.isNotBlank())){
                    OutlinedTextField(value=adminSearchQuery,
                        onValueChange={adminSearchQuery=it.take(70)},
                        label={Text("搜索发件人或主题")},
                        singleLine=true,
                        modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=7.dp))
                        Row(Modifier.fillMaxWidth().padding(horizontal=14.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            FilterChip(selected=query.startsWith("from:",true),onClick={adminSearchQuery="from:"},label={Text("发件人")})
                            FilterChip(selected=query.startsWith("subject:",true),onClick={adminSearchQuery="subject:"},label={Text("主题")})
                        }
                        Text("仅搜索当前加载的邮件元数据及已归纳来源。",Modifier.padding(horizontal=14.dp),style=MaterialTheme.typography.labelSmall)
                    }
                    if (!selectionActive && platforms.isNotEmpty() && sourceFiltersExpanded) Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),
                        horizontalArrangement=Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(selected=platform.isBlank(),onClick={platform=""},label={Text("全部来源")})
                        platforms.forEach { value -> FilterChip(selected=platform==value,onClick={platform=value},
                            label={Text(value+" · "+folderMail.count { it.intent?.platform==value })}) }
                    }
                    if(adminMessagesError.isNotBlank())
                        Text(adminMessagesError,modifier=Modifier.padding(14.dp),
                            color=MaterialTheme.colorScheme.error,
                            style=MaterialTheme.typography.bodySmall)
                    if(messages.isEmpty() && !adminBusy) {
                        Text(when {
                            !adminMessagesLoaded -> "邮件列表尚未验证，不能判定为空邮箱。"
                            spamFolder && spamCount==0 -> "暂无垃圾邮件（当前规则分类）。"
                            !spamFolder && spamCount==adminMessages.size && spamCount>0 -> "邮件均在垃圾邮件分类中。"
                            unreadOnly && adminMessages.isNotEmpty() -> "没有匹配的未读邮件，可关闭未读筛选。"
                            adminMessages.isNotEmpty() -> "搜索过滤了当前邮件，请清除搜索词。"
                            selected.messageCount>0 ->
                                "服务器邮箱统计为 "+selected.messageCount+
                                " 封，但本次返回 0 封。可能涉及已过期记录或同步异常，"+
                                "请核对网站邮箱地址及刷新。"
                            else -> "服务器确认该邮箱目前没有可显示邮件。"
                        },modifier=Modifier.padding(20.dp))
                    }
                    PullToRefreshBox(isRefreshing=adminInboxLoading,onRefresh={
                        if(unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&activeSection==MailSection.ADMIN&&!adminBusy&&!adminInboxLoading&&!selectionActive)openNativeAdminMailbox(selected)
                    },modifier=Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(messages.distinctBy { it.id },key={it.id},contentType={ "mail" }) { item ->
                            OrbitInboxMailRow(sender=item.sender,subject=item.subject,
                                receivedAt=formatNativeMessageTime(item.time),unread=!item.read,
                                possibleCode=NativeInboxFilter.matches(item.sender,item.subject,"",true),
                                historical=!adminMessagesLoaded,
                                enabled=canSelect,
                                selected=item.id in currentPicked,selectionMode=selectionActive,compact=compactAdminInbox,
                                onLongPress={selecting=true;picked=currentPicked+item.id},
                                onOpen={if(!selectionActive)openNativeAdminMessage(item.id) else picked=if(item.id in currentPicked)currentPicked-item.id else currentPicked+item.id},
                                sourceLabel=item.intent?.label().orEmpty(),
                                manualLabel=if(item.categoryOverride.isNotBlank())"人工分类："+AdminNativeModels.categories[item.categoryOverride].orEmpty() else "",
                                avatar={MailAvatar(item.sender,38)})
                        }
                    }
                    }
                }
            } else {
                Row(modifier=Modifier.fillMaxWidth()
                    .padding(horizontal=14.dp,vertical=8.dp),
                    horizontalArrangement=Arrangement.SpaceBetween,
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("邮箱列表 · ${adminMailboxes.size}",
                        style=MaterialTheme.typography.titleMedium)
                    Button(enabled=!adminBusy,onClick={
                        adminCreateLocal=""
                        adminCreateFailure=""
                        adminCreatePrivate=true
                        adminCreateDomain=adminPrivateDomainOptions.firstOrNull()?.domain.orEmpty()
                        adminCreateDomainQuery=""
                        adminCreateDomainExpanded=false
                        openNativeAdminCreateDialog()
                    }) { Text("＋ 新建邮箱") }
                }
                if(adminActivationNotice.isNotBlank())
                    Text(adminActivationNotice,
                        modifier=Modifier.padding(horizontal=15.dp,vertical=3.dp),
                        style=MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value=adminSearchQuery,
                    onValueChange={adminSearchQuery=it.take(70)},
                    label={Text("搜索邮箱地址")},
                    singleLine=true,
                    modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp)
                )
                AdminFilterFold(
                    label="管理员邮箱筛选",expanded=adminMailboxFiltersExpanded,
                    activeSummary="类型："+adminMailboxFilter,
                    onToggle={adminMailboxFiltersExpanded=!adminMailboxFiltersExpanded}
                ) {
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        listOf("全部","固定邮箱","临时邮箱").forEach { scope ->
                            FilterChip(selected=adminMailboxFilter==scope,
                                onClick={adminMailboxFilter=scope},
                                label={Text(scope,maxLines=1)})
                        }
                    }
                }
                val query=adminSearchQuery.trim()
                val boxes=adminMailboxes.filter { mailbox ->
                    (query.isBlank() || mailbox.address.contains(query,ignoreCase=true)) &&
                        (adminMailboxFilter=="全部" ||
                            (adminMailboxFilter=="固定邮箱" && mailbox.privateMailbox) ||
                            (adminMailboxFilter=="临时邮箱" && !mailbox.privateMailbox))
                }
                Text("匹配邮箱 ${boxes.size} / ${adminMailboxes.size}",
                    modifier=Modifier.padding(horizontal=16.dp,vertical=5.dp),
                    style=MaterialTheme.typography.labelSmall)
                if (boxes.isEmpty() && !adminBusy) Text(
                    "暂无管理员邮箱，或尚未获得列表权限。",
                    modifier=Modifier.padding(20.dp))
                PullToRefreshBox(isRefreshing=adminMailboxListLoading||adminBusy,onRefresh={
                    if(unlocked&&adminAuthenticated&&workspace==MailWorkspace.ADMIN&&activeSection==MailSection.ADMIN&&!adminBusy&&!adminMailboxListLoading)refreshNativeAdmin()
                },modifier=Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(modifier=Modifier.fillMaxSize()) {
                    items(boxes.distinctBy { it.privateMailbox to it.id },key={"${if(it.privateMailbox) "p" else "o"}:${it.id}"}) { box ->
                        val isActive=box.status=="active" &&
                            (box.privateMailbox || box.expiresAt>System.currentTimeMillis())
                        val activation=AdminMailboxActivationPolicy.forMailbox(
                            box,adminOrdinaryDomainOptions.map{it.domain}.toSet())
                        Row(modifier=Modifier.fillMaxWidth()
                            .clickable(enabled=!adminBusy && isActive) {
                                openNativeAdminMailbox(box)
                            }
                            .padding(horizontal=16.dp,vertical=12.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            MailAvatar(box.address)
                            Spacer(Modifier.padding(horizontal=8.dp))
                            Column(modifier=Modifier.weight(1f)) {
                                Text(box.address,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    style=MaterialTheme.typography.titleSmall)
                                Text((if(box.privateMailbox) "固定邮箱" else "临时邮箱") +
                                    " · " + (if(isActive) "已启用" else "已过期 / 离线"),
                                    style=MaterialTheme.typography.labelSmall)
                                if(activation!=null) Text("可恢复 · 前往一键激活",style=MaterialTheme.typography.labelSmall)
                                else if(box.unread>0) Text("${box.unread} 未读",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                            }
                            TextButton(onClick={copyMailboxAddress(box.address)}) {
                                Text("复制")
                            }
                            if(isActive) Text(" ›",color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
                }

            }
        }
    }

    @Composable
    private fun NativeAdminDeleteDialog() {
        val target = adminDeleteTarget ?: return
        AlertDialog(
            onDismissRequest = {
                if (!adminBusy) {
                    adminDeleteTarget = null
                    adminDeleteError = ""
                }
            },
            title = { Text("确认删除管理员邮箱？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.address, style=MaterialTheme.typography.titleMedium)
                    Text(if (target.privateMailbox)
                        "该固定邮箱及其已存邮件可能永久删除，此操作不可撤销。"
                    else "该临时邮箱将解除管理员归属并清理收信路由。已使用的域名和地址记录不代表可恢复。")
                    if (adminDeleteError.isNotBlank())
                        Text(adminDeleteError, color=MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(enabled=!adminBusy, onClick=::deleteNativeAdminMailbox) {
                    Text(if(adminBusy) "正在等待服务器确认…" else "确认永久删除")
                }
            },
            dismissButton = {
                TextButton(enabled=!adminBusy, onClick={
                    adminDeleteTarget=null
                    adminDeleteError=""
                }) { Text("取消") }
            }
        )
    }

    @Composable
    private fun NativeAdminCreateDialog() {
        val options = if (adminCreatePrivate) adminPrivateDomainOptions
            else adminOrdinaryDomainOptions
        val displayed = AdminDomainSelection.filter(options, adminCreateDomainQuery)
        val exact=adminCreateExactAddress()
        val existing=if(exact==null)null else adminMailboxes.firstOrNull {
            it.address.equals(exact,ignoreCase=true) &&
                it.privateMailbox==adminCreatePrivate && it.status=="active" &&
                (it.privateMailbox || it.expiresAt>System.currentTimeMillis())
        }
        val activation=adminCreateActivation()
        AlertDialog(
            onDismissRequest={ if(!adminBusy) {
                showAdminCreateDialog=false
                adminCreateDomainExpanded=false
            }},
            title={ Text("新建邮箱", style=MaterialTheme.typography.titleLarge) },
            text={
                Column(modifier=Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("选择用途", style=MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled=!adminBusy,onClick={
                            adminCreateFailure=""
                            adminCreatePrivate=true
                            adminCreateDomain=adminPrivateDomainOptions.firstOrNull()?.domain.orEmpty()
                            adminCreateDomainQuery=""
                            adminCreateDomainExpanded=false
                        }) { Text(if(adminCreatePrivate) "✓ 固定邮箱" else "固定邮箱") }
                        OutlinedButton(enabled=!adminBusy,onClick={
                            adminCreateFailure=""
                            adminCreatePrivate=false
                            adminCreateDomain=adminOrdinaryDomainOptions.firstOrNull()?.domain.orEmpty()
                            adminCreateDomainQuery=""
                            adminCreateDomainExpanded=false
                        }) { Text(if(!adminCreatePrivate) "✓ 临时邮箱" else "临时邮箱") }
                    }
                    Text(if(adminCreatePrivate) "使用已启用的管理员专用收信域名。"
                        else "使用服务器登记的临时邮箱域名。",
                        style=MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value=adminCreateLocal,
                        onValueChange={adminCreateLocal=it.take(if(adminCreatePrivate)32 else 64);adminCreateFailure=""},
                        isError=adminCreatePrivate&&!AdminPrivatePrefixPolicy.valid(adminCreateLocal),
                        label={Text("邮箱前缀（留空随机生成）")},
                        supportingText={if(adminCreatePrivate) Text("1–2 位字母或数字（需服务器启用）；3–32 位沿用原规则。保留字不可用。")},
                        singleLine=true,modifier=Modifier.fillMaxWidth())
                    Text("选择邮箱域名 · ${options.size} 个",
                        style=MaterialTheme.typography.labelMedium)
                    Box(modifier=Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            modifier=Modifier.fillMaxWidth(),
                            enabled=options.isNotEmpty() && !adminBusy,
                            onClick={adminCreateDomainExpanded=true}
                        ) {
                            Text(adminCreateDomain.ifBlank{"暂无已验证域名"},
                                maxLines=1,modifier=Modifier.weight(1f))
                            Icon(painterResource(R.drawable.ic_more),contentDescription="展开域名")
                        }
                        DropdownMenu(
                            expanded=adminCreateDomainExpanded,
                            onDismissRequest={adminCreateDomainExpanded=false},
                            modifier=Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(value=adminCreateDomainQuery,
                                onValueChange={adminCreateDomainQuery=it.take(60)},
                                label={Text("搜索或筛选域名")},
                                singleLine=true,
                                modifier=Modifier.padding(horizontal=10.dp))
                            if(displayed.isEmpty()) {
                                Text("未找到符合条件的域名",
                                    modifier=Modifier.padding(14.dp))
                            }
                            displayed.forEach { option ->
                                DropdownMenuItem(
                                    text={
                                        Column {
                                            Text(option.domain)
                                            Text(option.category + " · " +
                                                option.ingress.ifBlank{"已登记"},
                                                style=MaterialTheme.typography.labelSmall)
                                        }
                                    },
                                    onClick={
                                        adminCreateDomain=option.domain
                                        adminCreateFailure=""
                                        adminCreateDomainExpanded=false
                                        adminCreateDomainQuery=""
                                    }
                                )
                            }
                        }
                    }
                    if(options.isEmpty()) Text(
                        "没有可创建的域名。需要先在服务端完成域名验证和接入，不能通过手填绕过。",
                        color=MaterialTheme.colorScheme.error,
                        style=MaterialTheme.typography.bodySmall)
                    if(exact!=null) {
                        when {
                            existing!=null -> Text("该邮箱已启用，可直接打开收件箱。")
                            !adminCreatePrivate && adminCreateLookupBusy ->
                                Text("正在核对登记地址和恢复资格…")
                            activation!=null -> Text("找到已登记的原地址及可恢复路径。"+
                                "直接激活，不重复创建；已删除的旧邮件不会恢复。")
                            !adminCreatePrivate && adminCreateLookupReady &&
                                adminCreateLookupRows.any {
                                    it.address.equals(exact,ignoreCase=true) } ->
                                Text("该邮箱地址已保留，但服务器未授予恢复操作。"+
                                    "不能绕过原有保留及容量检查。")
                        }
                    }
                    if(adminCreateFailure.isNotBlank()) Text(adminCreateFailure,
                        color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                    if(adminCreateLookupNotice.isNotBlank())
                        Text(adminCreateLookupNotice,
                            color=MaterialTheme.colorScheme.error,
                            style=MaterialTheme.typography.bodySmall)
                    Text("创建前核对域名。只有服务器确认创建成功后才会刷新邮箱列表。",
                        style=MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton={
                when {
                    existing!=null -> Button(enabled=!adminBusy,onClick={
                        adminCreateLookupGeneration.incrementAndGet()
                        showAdminCreateDialog=false
                        openNativeAdminMailbox(existing)
                    }) { Text("打开已有邮箱") }
                    activation!=null -> Button(enabled=!adminBusy&&!adminCreateLookupBusy,
                        onClick={activateFromAdminCreate(activation)}) {
                        Text("一键激活原邮箱")
                    }
                    else -> Button(enabled=!adminBusy &&
                        options.any{it.domain==adminCreateDomain} &&
                        (!adminCreatePrivate || AdminPrivatePrefixPolicy.valid(adminCreateLocal)) &&
                        (adminCreatePrivate || adminCreateLocal.isBlank() ||
                            adminCreateLookupReady),
                        onClick=::createNativeAdminMailbox) {
                        Text(if(adminBusy) "创建中…" else "创建邮箱")
                    }
                }
            },
            dismissButton={
                TextButton(enabled=!adminBusy,onClick={
                    adminCreateLookupGeneration.incrementAndGet()
                    showAdminCreateDialog=false
                    adminCreateDomainExpanded=false
                }) { Text("取消") }
            }
        )
    }

    @Composable
    private fun SettingsContent(modifier: Modifier = Modifier) {
        var toolsExpanded by remember{mutableStateOf(false)}
        var aboutExpanded by remember{mutableStateOf(false)}
        var securityExpanded by remember{mutableStateOf(false)}
        var pushExpanded by remember{mutableStateOf(false)}
        var noticeExpanded by remember{mutableStateOf(false)}
        var appearanceExpanded by remember{mutableStateOf(false)}
        var accountExpanded by remember{mutableStateOf(false)}
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("应用设置", style = MaterialTheme.typography.titleLarge)
            OrbitSectionHeader("AVENQIR 与浏览器",toolsExpanded,{toolsExpanded=!toolsExpanded})
            if(toolsExpanded){
            OutlinedButton(
                onClick = ::openAvenqirTools,
                modifier = Modifier.fillMaxWidth()
            ) { Text("打开 AVENQIR · 浏览器标签页") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = ::selectAvenqirBrowser, modifier = Modifier.weight(1f)) { Text("选择浏览器") }
                OutlinedButton(onClick = ::openAvenqirCompatibility, modifier = Modifier.weight(1f)) { Text("兼容模式") }
            }
            Text("标签页由所选浏览器管理，使用该浏览器的登录状态及安全设置，不共享 Orbit 邮箱账号或设备授权。关闭标签页后再次打开从首页开始；后台请按需在网站退出登录。",
                style=MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = avenqirAutoCheck, onCheckedChange = ::updateAvenqirAutoCheck)
                Column(Modifier.weight(1f)) {
                    Text("启动时检查 AVENQIR 公开目录")
                    Text("解锁后按需检查，五分钟内不重复；不后台轮询。", style=MaterialTheme.typography.bodySmall)
                    Text(avenqirStatusLabel(), style=MaterialTheme.typography.labelSmall)
                }
            }
            }
            if(workspace==MailWorkspace.ORDINARY){
                OrbitSectionHeader("账户与装扮",accountExpanded,{accountExpanded=!accountExpanded})
                if(accountExpanded){
                OutlinedButton(onClick={openSection(MailSection.DECOR)},modifier=Modifier.fillMaxWidth()){Text("装扮与幸运字形")}
                var showReadOnlyHelp by remember { mutableStateOf(false) }
                OutlinedButton(onClick={showReadOnlyHelp=true},modifier=Modifier.fillMaxWidth()){Text("只读接入 · vivo 邮箱")}
                if(showReadOnlyHelp){
                    AlertDialog(
                        onDismissRequest={showReadOnlyHelp=false},
                        title={Text("只读接入")},
                        text={Text("在 Orbit 官方管理页核对邮箱并生成连接码，仅在自己手机的 Termux 中运行 orbit-mail enroll 后粘贴。启动用 orbit-mail start，停止用 orbit-mail stop。vivo 继续使用已有账号和证书。本 App 不保存连接码，也不启动服务或发送邮件。")},
                        confirmButton={TextButton(onClick={
                            showReadOnlyHelp=false
                            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://inbox.kango99w.de/admin/"))) }
                            catch (_: android.content.ActivityNotFoundException) { }
                        }){Text("打开官方管理页")}},
                        dismissButton={TextButton(onClick={showReadOnlyHelp=false}){Text("关闭")}}
                    )
                }
                OutlinedButton(onClick={openAccountOverview()},
                    modifier=Modifier.fillMaxWidth()) {
                    Text("账号详情 · 会员额度 · 注销")
                }
                }
            }
            Card(modifier=Modifier.fillMaxWidth(),
                colors=CardDefaults.cardColors(
                    containerColor=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.54f))) {
                Column(modifier=Modifier.padding(horizontal=12.dp,vertical=4.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    OrbitSectionHeader("外观与阅读",appearanceExpanded,{appearanceExpanded=!appearanceExpanded},subtitle=appearanceMode.title)
                    if(appearanceExpanded){
                    Text("主题仅影响 Orbit Mail 原生界面；随时切换，重新打开也会保留。",
                        style=MaterialTheme.typography.bodySmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf(
                        listOf(OrbitAppearanceMode.SYSTEM,OrbitAppearanceMode.DAY),
                        listOf(OrbitAppearanceMode.NIGHT,OrbitAppearanceMode.SOFT)
                    ).forEach { pair ->
                        Row(modifier=Modifier.fillMaxWidth(),
                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            pair.forEach { mode ->
                                FilterChip(
                                    selected=appearanceMode==mode,
                                    onClick={chooseAppearanceMode(mode)},
                                    label={Text(mode.title)},
                                    modifier=Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    Text(appearanceMode.description,
                        style=MaterialTheme.typography.labelMedium,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal=12.dp,vertical=2.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OrbitSectionHeader("关于 Orbit · "+BuildConfig.VERSION_NAME,aboutExpanded,{aboutExpanded=!aboutExpanded})
                    if(aboutExpanded){
                    SelectionContainer {
                        Text("Orbit Mail " + BuildConfig.VERSION_NAME +
                            "（Build " + BuildConfig.VERSION_CODE + "）",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("包名：" + BuildConfig.APPLICATION_ID,
                        style = MaterialTheme.typography.bodySmall)
                    Text("原生界面：Android Jetpack Compose。点击底部“管理员”应显示“管理员邮箱”原生页面，" +
                        "不会自动加载网站。只有手动选择标注“网页”的高级功能才会进入网站。",
                        style = MaterialTheme.typography.bodySmall)
                    Text("如果手机显示的版本号低于最新 GitHub APK，说明安装没有更新成功。" +
                        "不同 CI Debug 签名可能无法覆盖安装；卸载旧版会清除旧版应用本地数据和会话。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    Text("管理员登录、2FA 与邮箱阅读使用原生客户端；高级安全设置和恢复码仍由受保护网站负责。",style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal=12.dp,vertical=4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrbitSectionHeader("邮件提醒",noticeExpanded,{noticeExpanded=!noticeExpanded})
                    if(noticeExpanded){
                    Text("当前只支持应用使用期间的提醒；应用完全关闭后不保证送达。通知不包含邮箱、验证码或正文。",
                        style = MaterialTheme.typography.bodySmall)
                    Button(onClick = ::requestTestNotification) {
                        Icon(painterResource(R.drawable.ic_bell), contentDescription = null)
                        Spacer(Modifier.padding(horizontal = 3.dp))
                        Text("测试系统通知")
                    }
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal=12.dp,vertical=4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrbitSectionHeader("账户与安全",securityExpanded,{securityExpanded=!securityExpanded})
                    Text(if (nativeDeviceClient.isBound())
                        "本机已绑定原生 API · 有效期至 " +
                        java.text.DateFormat.getDateInstance().format(
                            java.util.Date(nativeDeviceClient.localExpiry()))
                        else "尚未绑定 Android 原生设备授权",
                        style = MaterialTheme.typography.bodySmall)
                    if(securityExpanded){
                    if (!nativeDeviceClient.isBound()) {
                        OutlinedButton(onClick = {
                            showNativeMail = true
                            openSection(MailSection.INBOX)
                        }) { Text("原生账号登录 · 不打开网页") }
                    }
                    if (nativeDeviceClient.isBound()) {
                        OutlinedButton(
                            enabled = !nativeApiLoading,
                            onClick = ::revokeNativeDeviceOnServer
                        ) { Text(if (nativeApiLoading) "正在撤销…" else "安全解绑 · 撤销服务器授权") }
                        OutlinedButton(onClick = { showClearDeviceConfirm = true }) { Text("只清除本机设备凭据") }
                    }
                    OutlinedButton(onClick = {
                        openSection(MailSection.ADMIN)
                        if (adminAuthenticated) openAdminNativePane("security")
                    }) {
                        Icon(painterResource(R.drawable.ic_shield), contentDescription = null)
                        Spacer(Modifier.padding(horizontal = 3.dp))
                        Text("Orbit Hub 通行密钥 / 2FA / 可信设备")
                    }
                    OutlinedButton(onClick = { showClearConfirm = true }) { Text("清除 APK 本机网站数据") }
                    Text("清理本地数据不会撤销服务器上的管理员会话。",
                        style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal=12.dp,vertical=4.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrbitSectionHeader("后台邮件推送（可选）",pushExpanded,{pushExpanded=!pushExpanded})
                    Text(backgroundPushStatus,style = MaterialTheme.typography.bodySmall)
                    if(pushExpanded || backgroundPushRevokePending){
                    Text("仅限绑定登录账号的邮箱，需 Firebase、服务器和通知权限。",style=MaterialTheme.typography.bodySmall)
                    if (backgroundPushOptIn) {
                        OutlinedButton(onClick = ::revokeBackgroundPush) { Text("撤销后台推送授权") }
                    } else if (backgroundPushRevokePending) {
                        Text("服务器撤销未确认前，不会自动重新登记。若服务端使用 FCM 通知消息，仍可能由系统直接显示，必须完成服务端撤销。",
                            style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = ::retryServerPushRevocation) {
                            Text("重试服务端撤销")
                        }
                    } else {
                        Button(onClick = ::requestBackgroundPush,enabled = OrbitPushConfig.configured) {
                            Text(if (OrbitPushConfig.configured) "开启后台邮件提醒" else "Firebase 尚未配置")
                        }
                    }
                    }
                }
            }
            OutlinedButton(onClick = { openSection(previousWebSection) }) { Text("返回邮箱") }
            OutlinedButton(onClick = ::lock) { Text("锁定应用") }
            HorizontalDivider()
            Text("Orbit Mail · Android 测试版。私人发信需独立授权；后台收信与推送尚未完成生产验收。",
                style = MaterialTheme.typography.labelSmall)
        }
    }

    @Composable
    private fun NativePairDialog() {
        AlertDialog(
            onDismissRequest = {
                showNativePairDialog = false
                nativePairPassword = ""
                nativePairTotp = ""
            },
            title = { Text("绑定 Android 设备") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("先登录应用内的普通账号。开启 2FA 时输入验证码；未开启时输入当前账号密码。设备授权可由服务器撤销。",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = nativePairLabel,
                        onValueChange = { nativePairLabel = it.take(60).replace("\n", "") },
                        label = { Text("设备名称") }, singleLine = true)
                    OutlinedTextField(value = nativePairTotp,
                        onValueChange = { nativePairTotp = it.take(24) },
                        label = { Text("2FA 验证码") }, singleLine = true)
                    OutlinedTextField(value = nativePairPassword,
                        onValueChange = { nativePairPassword = it.take(128) },
                        label = { Text("账号密码（无 2FA 时）") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = nativePairLabel.isNotBlank() &&
                    (nativePairTotp.isNotBlank() || nativePairPassword.isNotBlank()),
                    onClick = ::submitNativePair) { Text("验证并绑定") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showNativePairDialog = false
                    nativePairPassword = ""
                    nativePairTotp = ""
                }) { Text("取消") }
            }
        )
    }

    // Read existing local authentication only. Opening the calendar never
    // selects a mail tab, starts a login, refreshes mail or requests a handoff.
    private fun currentAgendaScope(): LocalAgendaScope? {
        if (!unlocked) return null
        return when (workspace) {
            MailWorkspace.ORDINARY -> LocalAgendaScope.ordinary(nativeDeviceClient.currentId())
            MailWorkspace.ADMIN -> {
                if (!adminAuthenticated || !exactAgendaAdmin || adminSessionUnknown) return null
                val sender = privateDraftScope()?.takeIf { !privateMailBusy && privateMailClient.hasLocalSession() }
                LocalAgendaScope.administrator(adminUsername, sender)
            }
        }
    }

    @Composable
    private fun AdminScreen() {
        LocalAgendaNavigation(privateSentStore, ::currentAgendaScope) { openCalendar ->
            MailWorkspaceScreen(openCalendar)
        }
    }

    @Composable
    private fun MailWorkspaceScreen(openCalendar: () -> Unit) {
        val composeFocus=workspace==MailWorkspace.ADMIN && activeSection==MailSection.PRIVATE &&
            showNativeToolsPanel && privateMailReady
        BackHandler {

            when {
                showTools -> showTools = false
                workspaceSwitcherExpanded -> workspaceSwitcherExpanded = false
                activeSection == MailSection.SETTINGS -> openSection(previousWebSection)
                composeFocus -> { if(!privateMailBusy) selectAdminNavigation(AdminDestinationTab.MAILBOXES) }
                (activeSection == MailSection.INBOX || activeSection == MailSection.MAILBOXES) && showNativeMail -> {
                    if (pendingNativeMessageId != null || nativeMailDetail != null) {
                        invalidateAttachmentSave()
                        ordinaryReadGeneration.incrementAndGet()
                        pendingNativeMessageId=null
                        nativeMailDetail=null
                    } else if (activeSection == MailSection.MAILBOXES) openSection(MailSection.INBOX)
                    else lock()
                }
                activeSection == MailSection.ADMIN && adminPane != "mailboxes" -> {
                    openAdminNativePane("mailboxes")
                }
                activeSection == MailSection.ADMIN && adminSelectedMessageId != null &&
                    showNativeToolsPanel -> {
                    adminSelectedMessageId = null
                    adminSelectedMessage = null
                }
                activeSection == MailSection.ADMIN && adminSelectedMailbox != null &&
                    showNativeToolsPanel -> {
                    adminSelectedMailbox = null
                    adminMessages = emptyList()
                }
                (activeSection == MailSection.ADMIN || activeSection == MailSection.TRANSFER) &&
                    !showNativeToolsPanel -> {
                    showNativeToolsPanel = true
                    if (activeSection == MailSection.ADMIN) refreshNativeAdmin()
                }
                (activeSection == MailSection.ADMIN || activeSection == MailSection.TRANSFER ||
                    activeSection == MailSection.PRIVATE) &&
                    showNativeToolsPanel -> openSection(MailSection.INBOX)
                (activeSection == MailSection.INBOX || activeSection == MailSection.MAILBOXES) &&
                    !showNativeMail -> {
                        showNativeMail = true
                        webLoginInProgress = false
                    }
                browser?.canGoBack() == true -> browser?.goBack()
                activeSection != MailSection.INBOX -> openSection(MailSection.INBOX)
                else -> lock()
            }
        }
        if (showClearDeviceConfirm && unlocked) {
            AlertDialog(
                onDismissRequest = { showClearDeviceConfirm = false },
                title = { Text("清除本机设备凭据？") },
                text = { Text("将删除本机设备密钥、离线邮件缓存及通知许可。下次需重新绑定。服务器设备授权仍需单独撤销。") },
                confirmButton = {
                    TextButton(onClick = {
                        showClearDeviceConfirm = false
                        nativeRequestGeneration.incrementAndGet()
                        ordinaryReadGeneration.incrementAndGet()
                        nativeOfflineCache.clear()
                        nativeLastSuccessfulSyncMs=0L
                        val transferOwner=nativeDeviceClient.currentId()
                        invalidateTransferReceive()
                        nativeDeviceClient.clearLocalBinding()
                        if(transferOwner!=null)purgeRevokedTransferCheckpoint(transferOwner)
                        setPushOptIn(false)
                        nativeApiActive = false
                        nativeInbox = null
                        nativeMailDetail = null
                        pendingNativeMessageId = null
                        ordinaryDetailCache.clear()
                        backgroundPushStatus = "本机通知已关闭；服务器设备登记仍须单独撤销。"
                        message = "仅本机密钥与通知许可已清除；须在网站设备管理撤销服务器授权。"
                    }) { Text("确认清除") }
                },
                dismissButton = { TextButton(onClick = { showClearDeviceConfirm = false }) { Text("取消") } }
            )
        }
        if (showClearConfirm) {
            AlertDialog(
                onDismissRequest = { showClearConfirm = false },
                title = { Text("清除本机网站数据？") },
                text = {
                    Text("将清除本 APK 中所有网站页面（含管理员）的 Cookie 和网站存储。"
                        + "普通账号的 Android Keystore 原生设备授权保留，不会重新绑定。"
                        + "同时清除本机日历记事、发信回执、草稿、联系人和管理员可信设备凭据，下次可能需要 2FA。服务器授权并未撤销；需在安全中心单独撤销。")
                },
                confirmButton = {
                    TextButton(onClick = ::clearLocalSession) { Text("清除并锁定") }
                },
                dismissButton = {
                    TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
                }
            )
        }
        if(adminGlyphBuyTarget!=null && adminAuthenticated &&
            workspace==MailWorkspace.ADMIN) {
            val item=adminGlyphBuyTarget!!
            AlertDialog(onDismissRequest={adminGlyphBuyTarget=null},
                title={Text("确认兑换管理员字符？")},
                text={Text(item.name+" · 消耗 "+item.price+
                    " 积分；成功与否以管理员服务器为准。")},
                confirmButton={TextButton(enabled=!adminGlyphBusy,onClick={
                    adminGlyphBuyTarget=null
                    mutateAdminGlyph("buy",item.id)
                }) {Text("确认兑换")}},
                dismissButton={TextButton(onClick={adminGlyphBuyTarget=null}){Text("取消")}})
        }
        if (showTools) MailToolsDialog()
        if (showNativePairDialog) NativePairDialog()
        if (showAdminCreateDialog && adminAuthenticated) NativeAdminCreateDialog()
        if (adminSelectedDomain != null && adminAuthenticated && workspace==MailWorkspace.ADMIN)
            AdminDomainDetailsDialog()
        if (adminSelectedRegistration != null && adminAuthenticated && workspace==MailWorkspace.ADMIN)
            AdminRegistrationDetailDialog()
        if (adminSelectedExternalEmail != null && adminAuthenticated &&
            workspace==MailWorkspace.ADMIN && adminPane=="records" &&
            adminLedgerTab=="external") {
            val selected=adminSelectedExternalEmail!!
            AdminExternalEmailDetailDialog(
                selected=selected,detail=adminSelectedExternalDetail,
                loading=adminExternalDetailBusy||adminBusy,error=adminExternalDetailError,
                onMutation={id,body,done->mutateUsageRecord(id,true,body,done)},
                onDismiss={
                    adminExternalDetailGeneration.incrementAndGet()
                    adminSelectedExternalEmail=null
                    adminSelectedExternalDetail=null
                    adminExternalDetailBusy=false
                },
                onRetry={
                    if(!adminExternalDetailBusy)loadAdminExternalDetail(selected)
                })
        }
        if (adminActivationTarget != null && adminAuthenticated &&
            workspace==MailWorkspace.ADMIN) AdminMailboxActivationDialog()
        if (adminDeleteTarget != null && adminAuthenticated) NativeAdminDeleteDialog()
        if (showAdminRegConfirm && adminAuthenticated && workspace==MailWorkspace.ADMIN)
            AlertDialog(onDismissRequest={showAdminRegConfirm=false},
                title={Text("确认更改全站注册规则？")},
                text={Text("变更会同时影响网页和 APK 的新用户注册。旧账号登录、收信不变。必须通过管理员密码与已启用的 2FA 验证。")},
                confirmButton={Button(onClick={
                    showAdminRegConfirm=false
                    submitAdminRegistrationControl()
                }){Text("确认保存")}},
                dismissButton={TextButton(onClick={showAdminRegConfirm=false}){Text("取消")}})

        if (adminRevokeTrustedTarget != null && adminAuthenticated) NativeAdminTrustedRevokeDialog()
        if(glyphBuyTarget!=null && workspace==MailWorkspace.ORDINARY)
            NativeGlyphBuyDialog()
        if (showCreateMailbox && nativeInbox != null) NativeCreateMailboxDialog(nativeInbox!!)
        if (showHumanVerificationPrompt && workspace==MailWorkspace.ORDINARY)
            HumanVerificationDialog()
        if (showNativeAccountDetails && workspace == MailWorkspace.ORDINARY)
            NativeAccountDetailDialog()
        if (showNativeClosureInfo && workspace == MailWorkspace.ORDINARY)
            NativeAccountClosureInfo()
        Scaffold(
            topBar = {
                // Single non-overlapping toolbar; account choice lives in a popup,
                // not a second permanent row. Scaffold reserves its measured height.
                if(composeFocus) Surface(shadowElevation=1.dp) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
                        TextButton(enabled=!privateMailBusy,onClick={selectAdminNavigation(AdminDestinationTab.MAILBOXES)}){Text("返回")}
                        Text("新邮件",modifier=Modifier.weight(1f),maxLines=1,
                            overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,style=MaterialTheme.typography.titleMedium)
                        TextButton(enabled=!privateMailBusy,onClick={launchNativeDocumentPicker(true)}){Text("附件")}
                        TextButton(onClick=::lock){Text("锁定")}
                    }
                } else Surface(shadowElevation=1.dp) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=8.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            TextButton(onClick={workspaceSwitcherExpanded = !workspaceSwitcherExpanded}) {
                                Text(if(workspace==MailWorkspace.ADMIN) "管理员邮箱 ▾" else "普通邮箱 ▾",
                                    maxLines=1,style=MaterialTheme.typography.labelLarge)
                            }
                            DropdownMenu(expanded=workspaceSwitcherExpanded,
                                onDismissRequest={workspaceSwitcherExpanded=false}) {
                                DropdownMenuItem(text={Text((if(workspace==MailWorkspace.ORDINARY)"✓ " else "")+"普通邮箱")},
                                    onClick={switchWorkspace(MailWorkspace.ORDINARY)})
                                DropdownMenuItem(text={Text((if(workspace==MailWorkspace.ADMIN)"✓ " else "")+"管理员")},
                                    onClick={switchWorkspace(MailWorkspace.ADMIN)})
                                HorizontalDivider()
                                DropdownMenuItem(text={Text("返回应用入口")},onClick={workspaceSwitcherExpanded=false;updateResumeOrbitPreference(false);lock()})
                            }
                        }
                        LocalAgendaButton(openCalendar)
                        if(workspace==MailWorkspace.ADMIN) IconButton(onClick={openSection(MailSection.SETTINGS)}) {
                            Icon(painterResource(R.drawable.ic_settings),contentDescription="应用设置")
                        }
                        TextButton(onClick=::lock) { Text("锁定") }
                    }
                }
            },
            bottomBar = {
                if(!composeFocus) NavigationBar {
                    if(workspace==MailWorkspace.ORDINARY) {
                        WorkspaceNavigation.ordinaryBottomTabs.forEach { section ->
                            NavigationBarItem(
                                selected=section==activeSection || (section==MailSection.SETTINGS && activeSection==MailSection.DECOR),
                                onClick={openSection(section)},
                                icon={
                                    Icon(painterResource(when(section){
                                        MailSection.INBOX -> R.drawable.ic_mail
                                        MailSection.MAILBOXES -> R.drawable.ic_folder
                                        MailSection.TRANSFER -> R.drawable.ic_file
                                        MailSection.DECOR -> R.drawable.ic_admin
                                        MailSection.SETTINGS -> R.drawable.ic_settings
                                        else -> R.drawable.ic_mail
                                    }),contentDescription=null)
                                },
                                label={Text(section.label)},
                                alwaysShowLabel=true
                            )
                        }
                    } else {
                        WorkspaceNavigation.adminTabs.forEach { tab ->
                            val selected=if(tab==AdminDestinationTab.PRIVATE)
                                activeSection==MailSection.PRIVATE
                            else activeSection==MailSection.ADMIN && adminPane==tab.pane
                            NavigationBarItem(
                                selected=selected,
                                onClick={selectAdminNavigation(tab)},
                                icon={
                                    Icon(painterResource(when(tab){
                                        AdminDestinationTab.MAILBOXES -> R.drawable.ic_mail
                                        AdminDestinationTab.DOMAINS -> R.drawable.ic_folder
                                        AdminDestinationTab.RECORDS -> R.drawable.ic_file
                                        AdminDestinationTab.PRIVATE -> R.drawable.ic_mail
                                        AdminDestinationTab.SECURITY -> R.drawable.ic_shield
                                    }),contentDescription=null)
                                },
                                label={Text(tab.label)},
                                alwaysShowLabel=true
                            )
                        }
                    }
                }
            }
        ) { inner ->
            Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner)) {
                val snapshot = nativeInbox
                val publicSelected = activeSection == MailSection.INBOX ||
                    activeSection == MailSection.MAILBOXES
                val nativeVisible = publicSelected && showNativeMail
                val transferWebVisible = activeSection == MailSection.TRANSFER && !showNativeToolsPanel
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // Each WebView is mounted only after the section's first visit,
                    // then remains attached and retains its DOM/session across tabs.
                    if (publicSelected && !nativeVisible) AndroidView(
                        factory = { obtainBrowser(MailSection.INBOX) },
                        update = {
                            it.visibility = if (publicSelected && !nativeVisible) View.VISIBLE else View.INVISIBLE
                        },
                        modifier = Modifier.fillMaxSize().alpha(
                            if (publicSelected && !nativeVisible) 1f else 0f
                        )
                    )
                    if (transferWebVisible) {
                        AndroidView(
                            factory = { obtainBrowser(MailSection.TRANSFER) },
                            update = {
                                it.visibility = if (transferWebVisible) View.VISIBLE else View.INVISIBLE
                            },
                            modifier = Modifier.fillMaxSize().alpha(
                                if (transferWebVisible) 1f else 0f
                            )
                        )
                    }
                    if (nativeVisible) {
                        Surface(modifier = Modifier.align(Alignment.TopCenter).widthIn(max=840.dp).fillMaxSize()) {
                            if (nativeMailDetail != null &&
                                pendingNativeMessageId == nativeMailDetail?.id) {
                                NativeMailDetailContent(nativeMailDetail!!)
                            } else if (pendingNativeMessageId != null) {
                                NativeMailLoadingContent()
                            } else if (!nativeDeviceClient.isBound()) {
                                NativeLoginContent()
                            } else if (snapshot != null) {
                                NativeInboxContent(snapshot, activeSection == MailSection.MAILBOXES)
                            } else {
                                NativeMailboxLanding(activeSection == MailSection.MAILBOXES)
                            }
                        }
                    }
                    if (activeSection == MailSection.TRANSFER && showNativeToolsPanel) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            NativeTransferContent()
                        }
                    }
                    if (activeSection == MailSection.ADMIN && showNativeToolsPanel) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            NativeAdminContent()
                        }
                    }
                    if (activeSection == MailSection.PRIVATE && showNativeToolsPanel) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            NativePrivateMailContent(openCalendar)
                        }
                    }
                    if (activeSection == MailSection.DECOR && showNativeToolsPanel) {
                        Surface(modifier=Modifier.fillMaxSize()) { NativeGlyphContent() }
                    }
                    if (activeSection == MailSection.SETTINGS) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            SettingsContent(Modifier.fillMaxSize())
                        }
                    }
                }
                if (message.isNotBlank()) {
                    Text(
                        text = message,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }

    private fun clearLocalSession() {
        invalidateTransferReceive()
        invalidateAttachmentSave()
        clearNativeCreateDraft()
        showClearConfirm = false
        resetPrivateDraftIdentity()
        val draftsCleared=privateDraftStore.clearAll()
        val contactsCleared=privateContactsStore.clearAll()
        val triageCleared=adminTriageStore.clearAll()
        val sentCleared=privateSentStore.clearAll()
        if (!draftsCleared || !contactsCleared || !sentCleared || !triageCleared) message="部分本地草稿、联系人、日历记事或提交记录未确认清除。"
        clearPrivateCompose()
        privateMailGeneration.incrementAndGet()
        privateMailClient.invalidate()
        privateMailReady = false
        privateMailBusy = false
        adminGeneration.incrementAndGet()
        nativeAdminClient.invalidatePendingResponses()
        // Explicit local data erasure also forgets the native-only admin trust token.
        // Normal biometric locking still preserves the trusted-device credential.
        nativeAdminClient.clearNativeTrustedDevice()
        glyphGeneration.incrementAndGet()
        glyphClient.invalidate()
        glyphSnapshot = null
        glyphBusy = false
        glyphSiteSession = false
        adminBusy = false
        adminAuthenticated = false
        adminMailboxes = emptyList()
        adminMessages = emptyList()
        adminSelectedMailbox = null
        adminSelectedMessage = null
        adminSelectedMessageId = null
        adminPane = "mailboxes"
        adminManagedDomains = emptyList()
        adminRecordedAddresses = emptyList()
        adminActivationGeneration.incrementAndGet()
        adminActivationTarget=null
        adminActivationError=""
        adminActivationNotice=""
        adminMutationNotice=""
        adminSecurityState = null
        adminInventoryDomains = emptyList()
        adminInventoryStatus = ""
        adminSelectedDomain = null
        adminRegisteredAccounts = emptyList()
        adminSelectedRegistration = null
        adminDeleteTarget = null
        adminRevokeTrustedTarget = null
        // Website CookieManager and native Keystore grants are separate auth realms.
        // Do not revoke or erase the account grant merely because website data
        // (including the administrator WebView session) was cleared.
        nativeApiActive = false
        nativeInbox = null
        sectionBrowsers.values.forEach { it.stopLoading() }
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            runOnUiThread {
                sectionBrowsers.forEach { (scope, web) ->
                    web.clearHistory()
                    web.loadUrl(scope.address ?: MailSection.INBOX.address!!)
                }
                nativeInbox = null
                message = "网站数据与本机管理员可信凭据已清除；普通原生设备授权保留，管理员需重新登录。"
            }
        }
        lock()
    }

    private fun lock() {
        clearAdminBriefAway()
        adminTrustThisDevice=false;adminTrustDays=7
        closeRepi()
        nativeMutationGeneration.incrementAndGet();nativeMutationBusy=false;nativeMutationNotice="";nativeMutationDevice=null
        invalidateTransferReceive()
        invalidateAttachmentSave()
        clearNativeCreateDraft()
        showOrdinaryMailSearch=false
        showAdminMailSearch=false
        showInternalMail=false
        confirmAdminFriendsEntry=false
        showAdminVerificationCenter=false
        nativeListValidator = null
        SensitiveMailClipboard.clearOwned(this)
        nativeSearchQuery = ""
        nativeCodesOnly = false
        unlocked = false
        adminTriageStore.invalidate()
        adminQuickActionsExpanded=false
        cancelWebFileSelection()
        pickerPending = false
        pickerLaunchedAtMs = 0L
        showClearDeviceConfirm = false
        showClearConfirm = false
        showProductChooser = true
        adminPasskeyGeneration.incrementAndGet()
        nativeAdminPasskeys.cancel()
        cancelAdminPasswordCredentialAction()
        adminPasskeyCapability=null
            adminPasskeyEnrollment=null
            adminPasskeyEnrollmentNotice="尚未核实服务器登记状态"
        adminPasskeyProbeAtMs=0L
        adminPasskeyProbeBusy=false
        adminPasskeyBusy=false
        adminPasskeySheetAtMs=0L
        adminPasskeyAvailability="尚未核验通行密钥服务"
            adminPasskeyReauthAction=""
        // An explicit lock, logout or failure must never preserve fast return.
        // onStop() may install a new short-lived ticket AFTER scrubbing state.
        adminFastResumeBackgroundAtMs = 0L
        // Plaintext from read messages is never retained after local lock.
        ordinaryReadGeneration.incrementAndGet()
        ordinaryDetailCache.clear()
        adminDetailCache.clear()
        adminInboxReadGeneration.incrementAndGet()
        adminDetailReadGeneration.incrementAndGet()
        adminInboxLoading=false
        adminRestoreGeneration.incrementAndGet()
        adminRestoreChecking=false
        adminQuickMenuOpen=false
        adminLoadedAt.clear()
        adminActivationGeneration.incrementAndGet()
        adminActivationTarget=null
        adminActivationError=""
        adminActivationNotice=""
        adminMutationNotice=""
        adminExternalDetailGeneration.incrementAndGet()
        adminExternalEmails=emptyList()
        adminRegistrationFetchLimit=100
        adminSelectedExternalEmail=null
        adminSelectedExternalDetail=null
        adminExternalDetailBusy=false
        showHumanVerificationPrompt=false
        humanVerificationFlow=false
        humanVerificationBaseline=emptySet()
        nativeDeviceClient.cancelPendingLogin()
        nativeOfflineCache.cancelPendingWrites()
        nativeLastSuccessfulSyncMs=0L
        accountOverviewGeneration.incrementAndGet()
        accountOverviewClient.invalidate()
        accountOverview = null
        accountOverviewBusy = false
        accountOverviewError = ""
        showNativeClosureInfo = false
        privateMailGeneration.incrementAndGet()
        privateMailClient.invalidate()
        privateMailBusy = false
        privateMailError = ""
        privateMailNotice = ""
        // Keep the server-bound private cookie for next biometric unlock,
        // but never retain secret compose text in the locked UI.
        resetPrivateDraftIdentity()
        privateMailFrom=NativePrivateMailClient.SENDERS.first()
        privateMailTo = ""
        privateMailCc = ""
        privateMailBcc = ""
        privateMailSubject = ""
        privateMailText = ""
        privateMailScheduledAt = ""
        privateMailFiles = emptyList()
        privateMailExpandCc = false
        privateMailSenderDropdown = false
        privateMailLastScheduledId = ""
        privateMailRequestId = UUID.randomUUID().toString()
        adminGeneration.incrementAndGet()
        nativeAdminClient.invalidatePendingResponses()
        adminGlyphGeneration.incrementAndGet()
        adminGlyphSnapshot=null
        adminGlyphBusy=false
        adminGlyphError=""
        adminGlyphBuyTarget=null
        glyphGeneration.incrementAndGet()
        glyphClient.invalidate()
        glyphSnapshot = null
        glyphBusy = false
        glyphSiteSession = false
        adminBusy = false
        adminMailboxListLoading=false
        adminLoginVerificationPending=false
        adminAuthenticated = false
        adminSessionUnknown = false
        adminPasswordSavePending=null
        adminSignInPassword = ""
        adminRegPassword = ""
        adminRegTotp = ""
        adminRegPolicy = null
        adminRegMessage = ""
        showAdminRegConfirm = false
        adminTotpCode = ""
        adminTotpRequired = false
        adminMailboxes = emptyList()
        adminMessages = emptyList()
        adminSelectedMailbox = null
        adminSelectedMessage = null
        adminSelectedMessageId = null
        adminPane = "mailboxes"
        adminManagedDomains = emptyList()
        adminRecordedAddresses = emptyList()
        adminSecurityState = null
        adminInventoryDomains = emptyList()
        adminInventoryStatus = ""
        adminSelectedDomain = null
        adminRegisteredAccounts = emptyList()
        adminSelectedRegistration = null
        adminDeleteTarget = null
        adminRevokeTrustedTarget = null
        showAdminCreateDialog = false
        showNativeAccountDetails = false
        nativeRequestGeneration.incrementAndGet()
        nativeApiLoading = false
        showNativePairDialog = false
        pendingPairNonce = null
        nativePairPassword = ""
        nativePairTotp = ""
        nativeLoginPassword = ""
        nativeLoginTotp = ""
        nativeLoginBusy = false
        nativePickedFiles = emptyList()
        nativeApiActive = false
        nativeInbox = null
        nativeMailDetail=null
        pendingNativeMessageId=null
        browser?.onPause()
        browser?.pauseTimers()
        message = "已锁定。需要再次通过设备身份验证。"
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun obtainBrowser(section: MailSection): WebView {
        val key = BrowserSessionRouting.key(section)
        // Hard fail-closed: in-app admin content must never create a WebView,
        // even if future navigation code accidentally targets this scope.
        check(key != MailSection.ADMIN) { "Administrator must use native Compose, not WebView" }
        sectionBrowsers[key]?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        CookieManager.getInstance().setAcceptCookie(true)
        val view = WebView(this)
        WebView.setWebContentsDebuggingEnabled(false)
        view.settings.apply {
            javaScriptEnabled = true // Required by this first-party admin website.
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            safeBrowsingEnabled = true
            setGeolocationEnabled(false)
            mediaPlaybackRequiresUserGesture = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        if (key == MailSection.INBOX) {
        // Pair response is accepted only from the exact first-party main frame
        // and for the outstanding user-initiated nonce. No cookie or password returned.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                view, "orbitNativeDeviceBinding", setOf("https://inbox.kango99w.de"),
                WebViewCompat.WebMessageListener { sender,data,origin,mainFrame,_ ->
                    if (data.type != WebMessageCompat.TYPE_STRING ||
                        !NativeInboxPolicy.acceptsSource(
                            origin.scheme,origin.host,origin.port,mainFrame,sender.url
                        ) || (data.data?.length ?: 513) > 512) return@WebMessageListener
                    val event = try { JSONObject(data.data) } catch (_: Exception) { return@WebMessageListener }
                    if (event.optInt("v") != 1 ||
                        event.keys().asSequence().toSet() !=
                            setOf("v","kind","nonce","device_id","expires_at"))
                        return@WebMessageListener
                    runOnUiThread {
                        if (!unlocked || publicWebView() !== view ||
                            pendingPairNonce == null ||
                            event.optString("nonce") != pendingPairNonce) return@runOnUiThread
                        pendingPairNonce = null
                        when (event.optString("kind")) {
                            "paired" -> {
                                if (nativeDeviceClient.completePair(
                                        event.optString("device_id"),event.optLong("expires_at",0L))) {
                                    message = "设备绑定成功。正在连接原生邮箱 API。"
                                    nativeRequestGeneration.incrementAndGet()
                                    nativeApiLoading = false
                                    nativeApiActive = false
                                    nativeInbox = null
                                    refreshNativeApi()
                                } else message = "设备授权返回值无效，未保存本机凭据。"
                            }
                            "disabled" -> message = "服务器尚未开放原生设备 API，原有登录和邮件不受影响。"
                            "rejected" -> message = "设备绑定被服务器拒绝，请确认账户、密码或 2FA。"
                        }
                    }
                }
            )
        }
        // The only website→Android channel carries one constant event, never
        // administrator identity, cookies, TOTP, message content or native commands.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                view,
                "orbitAdminMailNotice",
                setOf("https://inbox.kango99w.de"),
                WebViewCompat.WebMessageListener { sender, data, origin, mainFrame, _ ->
                    if (data.type != WebMessageCompat.TYPE_STRING ||
                        !MailNoticePolicy.accepts(
                            origin.scheme, origin.host, origin.port, mainFrame, data.data
                        ) ||
                        !AdminUrlPolicy.isTrustedMainFrame(sender.url ?: "")
                    ) return@WebMessageListener
                    runOnUiThread {
                        if (!unlocked) return@runOnUiThread
                        val stamp = SystemClock.elapsedRealtime()
                        if (!MailNoticePolicy.canDeliver(stamp, lastNewMailNoticeAtMs)) return@runOnUiThread
                        if (showMailNotification()) lastNewMailNoticeAtMs = stamp
                    }
                }
            )
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                view,"orbitMobilePushStatus",setOf("https://inbox.kango99w.de"),
                WebViewCompat.WebMessageListener { sender, data, origin, mainFrame, _ ->
                    if (data.type != WebMessageCompat.TYPE_STRING ||
                        !NativeInboxPolicy.acceptsSource(
                            origin.scheme,origin.host,origin.port,mainFrame,sender.url
                        ) || data.data !in setOf("registered","revoked","disabled","error"))
                        return@WebMessageListener
                    runOnUiThread {
                        when (data.data) {
                            "registered" -> {
                                if (BackgroundPushConsent.mayDeliver(
                                    backgroundPushOptIn,backgroundPushRevokePending))
                                    backgroundPushStatus = "服务器已登记本机后台提醒"
                            }
                            "revoked" -> {
                                if (backgroundPushRevokePending) {
                                    setPushOptIn(false)
                                    setPushRevokePending(false)
                                    backgroundPushStatus = "服务器已确认撤销本机推送授权"
                                }
                            }
                            "disabled" -> backgroundPushStatus = "服务器 FCM 推送尚未上线"
                            "error" -> backgroundPushStatus =
                                if (backgroundPushRevokePending)
                                    "本机提醒已停用，但服务器撤销失败；请重试。"
                                else "服务器拒绝登记；检查账号与配置"
                        }
                    }
                }
            )
        }
        // Only the exact public first-party document can request a human
        // challenge prompt. It cannot provide or consume CAPTCHA answers.
        if (key == MailSection.INBOX && WebViewFeature.isFeatureSupported(
            WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                view,"orbitMailChallenge",setOf("https://inbox.kango99w.de"),
                WebViewCompat.WebMessageListener { sender,data,origin,mainFrame,_ ->
                    if(data.type!=WebMessageCompat.TYPE_STRING ||
                        !NativeHumanVerificationPolicy.trustedSource(
                            origin.scheme,origin.host,origin.port,mainFrame,sender.url))
                        return@WebMessageListener
                    val challenge=NativeHumanVerificationPolicy.parse(data.data)
                        ?: return@WebMessageListener
                    runOnUiThread {
                        if(!unlocked || workspace!=MailWorkspace.ORDINARY ||
                            nativeDeviceClient.isBound() || publicWebView() !== view ||
                            !isCurrentPublicMailDocument())return@runOnUiThread
                        requestHumanVerification(challenge.code)
                    }
                }
            )
        }
        if (key == MailSection.INBOX && WebViewFeature.isFeatureSupported(
            WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                view,"orbitMailDetail",setOf("https://inbox.kango99w.de"),
                WebViewCompat.WebMessageListener { sender,data,origin,mainFrame,_ ->
                    if (data.type != WebMessageCompat.TYPE_STRING ||
                        !NativeInboxPolicy.acceptsSource(
                            origin.scheme,origin.host,origin.port,mainFrame,sender.url
                        )) return@WebMessageListener
                    val event=NativeMailDetailPolicy.parse(data.data)
                        ?: return@WebMessageListener
                    runOnUiThread {
                        if (!unlocked || nativeDeviceClient.isBound() ||
                            publicWebView() !== view || !isCurrentPublicMailDocument())
                            return@runOnUiThread
                        when (event) {
                            NativeMailDetailEvent.Clear -> nativeMailDetail=null
                            is NativeMailDetailEvent.Detail -> {
                                val detail=event.data
                                if (pendingNativeMessageId == detail.id &&
                                    nativeInbox?.currentId == detail.mailboxId &&
                                    nativeInbox?.locked == false) {
                                    nativeMailDetail=detail
                                    showNativeMail=true
                                }
                            }
                        }
                    }
                }
            )
        }
        // Separate read-only mirror: main-frame, exact origin, exact first-party
        // public mailbox route. No cookie/token exposure or native command handler.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                view, "orbitMailSnapshot", setOf("https://inbox.kango99w.de"),
                WebViewCompat.WebMessageListener { sender, data, origin, mainFrame, _ ->
                    if (data.type != WebMessageCompat.TYPE_STRING ||
                        !NativeInboxPolicy.acceptsSource(
                            origin.scheme, origin.host, origin.port, mainFrame, sender.url
                        )
                    ) return@WebMessageListener
                    val event = NativeInboxPolicy.parse(data.data) ?: return@WebMessageListener
                    runOnUiThread {
                        if (!unlocked || nativeDeviceClient.isBound()) return@runOnUiThread
                        when (event) {
                            NativeInboxEvent.Clear -> nativeInbox = null
                            is NativeInboxEvent.Snapshot -> {
                                if (nativeInbox?.currentId != event.data.currentId) {
                                    nativeMailDetail=null
                                    pendingNativeMessageId=null
                                }
                                val prior=nativeInbox
                                if (NewMailArrivalPolicy.hasArrival(prior,event.data)) {
                                    val stamp=SystemClock.elapsedRealtime()
                                    if (MailNoticePolicy.canDeliver(stamp,lastNewMailNoticeAtMs) &&
                                        showMailNotification()) lastNewMailNoticeAtMs=stamp
                                }
                                nativeInbox = event.data
                                tryRegisterPush()
                                if(humanVerificationFlow) {
                                    // Completing the challenge itself is NOT a
                                    // successful create. Only a newly returned
                                    // mailbox permits automatic Compose return.
                                    val created=event.data.mailboxes.any {
                                        it.id !in humanVerificationBaseline
                                    }
                                    if(created) {
                                        humanVerificationFlow=false
                                        humanVerificationBaseline=emptySet()
                                        showHumanVerificationPrompt=false
                                        webLoginInProgress=false
                                        showNativeMail=true
                                    }
                                } else if (webLoginInProgress &&
                                    (activeSection == MailSection.INBOX || activeSection == MailSection.MAILBOXES)) {
                                    webLoginInProgress = false
                                    showNativeMail = true
                                }
                            }
                        }
                    }
                }
            )
        }
        } // First-party inbox/notification bridge belongs only to public mail.
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean {
                if (view == null || sectionBrowsers[key] !== view) return true
                if (!request.isForMainFrame) return false
                val url = request.url.toString()
                if (AdminUrlPolicy.isTrustedMainFrame(url)) return false
                if (request.hasGesture() && AdminUrlPolicy.isExternalHttps(url)) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, request.url)
                            .addCategory(Intent.CATEGORY_BROWSABLE))
                    } catch (_: ActivityNotFoundException) {
                        message = "系统浏览器不可用。"
                    }
                } else {
                    message = "已拦截非管理员网站的自动跳转。"
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (view == null || sectionBrowsers[key] !== view) return
                if (webFileOwner === view) {
                    cancelWebFileSelection()
                    pickerPending = false
                    pickerLaunchedAtMs = 0L
                }
                // Do not display a stale native inbox during any new full-page navigation.
                if (key == MailSection.INBOX) {
                    nativeInbox = null
                    nativeMailDetail = null
                    pendingNativeMessageId = null
                }
                if (url == null || !AdminUrlPolicy.isTrustedMainFrame(url)) {
                    view?.stopLoading()
                    message = "页面来源不符合管理员域名限制。"
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view == null || sectionBrowsers[key] !== view) return
                if (url != null && AdminUrlPolicy.isTrustedMainFrame(url) &&
                    BrowserSessionRouting.key(activeSection) == key) {
                    message = ""
                    CookieManager.getInstance().flush()
                }
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler, error: SslError) {
                handler.cancel() // Never proceed on certificate errors.
                message = "证书校验失败，已阻止连接。"
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest, error: WebResourceError) {
                if (view == null || sectionBrowsers[key] !== view) return
                if (request.isForMainFrame) {
                    if (key == MailSection.INBOX) nativeInbox = null
                    if (BrowserSessionRouting.key(activeSection) == key)
                        message = "页面加载失败，请检查网络后重试。"
                }
            }

            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                // A renderer can report termination after its old WebView was
                // already evicted. It may not invalidate a newly created page.
                if (view == null || sectionBrowsers[key] !== view) return true
                if (webFileOwner === view) cancelWebFileSelection()
                (view.parent as? ViewGroup)?.removeView(view)
                sectionBrowsers.remove(key)
                view.destroy()
                lock()
                message = "网页进程意外退出，重新解锁后可恢复管理页面。"
                return true
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.deny() // No camera/microphone/location access from web content.
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: android.webkit.ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null) return false
                val source = webView?.url
                if (!unlocked || webView == null || webView !== browser || pickerPending ||
                    documentPickerOutstanding || source == null ||
                    !AdminUrlPolicy.isTrustedMainFrame(source) ||
                    sectionBrowsers[key] !== webView) {
                    filePathCallback.onReceiveValue(null)
                    return true
                }
                pendingFileCallback = filePathCallback
                webFileOwner = webView
                webFileSourceUrl = source
                documentPickerOutstanding = true
                allowMultipleFiles = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                val accepted = fileChooserParams?.acceptTypes.orEmpty().map { it.trim() }
                    .filter { it.matches(Regex("^[A-Za-z0-9.+*-]+/[A-Za-z0-9.+*-]+$")) }
                    .ifEmpty { listOf("*/*") }
                    .toTypedArray()
                return try {
                    pickerPending = true
                    pickerLaunchedAtMs = SystemClock.elapsedRealtime()
                    if (allowMultipleFiles) multipleFilePicker.launch(accepted)
                    else singleFilePicker.launch(accepted)
                    true
                } catch (_: Exception) {
                    documentPickerOutstanding = false
                    cancelWebFileSelection()
                    pickerPending = false
                    pickerLaunchedAtMs = 0L
                    true
                }
            }
        }
        view.setDownloadListener { _, _, _, _, _ ->
            message = "下载暂未开放；请通过网页版完成敏感附件下载。"
        }
        sectionBrowsers[key] = view
        val initial = when (key) {
            MailSection.ADMIN -> error("Administrator WebView is disabled; use Compose")
            MailSection.TRANSFER ->
                (pendingTransferUrl ?: MailSection.TRANSFER.address!!).also { pendingTransferUrl = null }
            MailSection.INBOX ->
                (pendingPublicUrl ?: MailSection.INBOX.address!!).also { pendingPublicUrl = null }
            else -> MailSection.INBOX.address!!
        }
        view.loadUrl(initial)
        if (BrowserSessionRouting.key(activeSection) != key) view.onPause()
        else if (unlocked) view.resumeTimers()
        // resumeTimers is process-wide: re-arm it only for a visibly opened
        // first-party fallback after a previous lock suspended the engine.
        return view
    }

    override fun onStart() {
        super.onStart()
        // Leaving through the trusted Android document picker is not a new login,
        // unless the device was locked or the bounded return window has expired.
        if (pickerPending && !pickerReturnAllowed()) lock()
    }

    override fun onPostResume() {
        super.onPostResume()
        // Once per fresh Activity launch; never automatically reprompt after cancellation.
        if (initialUnlockPending && !unlocked) requestUnlock()
    }

    override fun onPause() {
        repiForeground=false
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        repiForeground=true
        val away = adminBriefAwayAtMs
        if (away != 0L) {
            clearAdminBriefAway()
            val safe = unlocked && !showProductChooser && workspace == MailWorkspace.ADMIN &&
                adminAuthenticated && !adminBusy && !adminPasskeyBusy && !adminPasskeyProbeBusy &&
                AdminFastResumePolicy.allowed(adminLastServerVerifiedAtMs, away,
                    SystemClock.elapsedRealtime(), !adminDeviceAvailable())
            if (!safe) lock()
            else {
                // Require a fresh server status, not a second login or biometric.
                // No authenticated UI or mutation is available before it succeeds.
                adminAuthenticated = false
                adminSessionUnknown = true
                refreshNativeAdmin()
            }
        }
        if (pickerPending && !pickerReturnAllowed()) lock()
        if(repiVaultBusy && !hasRepiVaultSheet()) lock()
        if(adminSystemCredentialBusy && !hasActiveCredentialSheet()) lock()
        if(adminPasskeySheetAtMs>0L && !hasPasskeySheet()) lock()
        refreshAvenqirPublicStatus()
        if (unlocked && !showProductChooser) {
            browser?.resumeTimers()
            browser?.onResume()
            if(workspace==MailWorkspace.ORDINARY && !adminRestoreChecking) {
                if (nativeDeviceClient.isBound()) refreshNativeApiIfNeeded()
                else requestMissingNativeSnapshot()
            } else if(workspace==MailWorkspace.ADMIN && adminAuthenticated && !adminBusy && !adminPasskeyBusy && !adminPasskeyProbeBusy) {
                val now=SystemClock.elapsedRealtime()
                val selected=adminSelectedMailbox
                if(selected!=null && (adminLastMessageSyncMs==0L ||
                    now-adminLastMessageSyncMs>30_000L)) {
                    openNativeAdminMailbox(selected)
                } else if(selected==null && (adminLastMailboxSyncMs==0L ||
                    now-adminLastMailboxSyncMs>30_000L)) {
                    refreshNativeAdmin()
                }
            }
            tryRegisterPush()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        updateRepiCapture()
        if (hasFocus) SensitiveMailClipboard.clearExpired(this)
    }

    override fun onStop() {
        if ((pickerPending && pickerReturnAllowed()) || hasActiveCredentialSheet() || hasRepiVaultSheet() ||
            hasPasskeySheet()) {
            browser?.onPause()
            browser?.pauseTimers()
        } else {
            val now = SystemClock.elapsedRealtime()
            val deviceLocked = (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceLocked
            val canOfferFastAdminReturn = unlocked && !showProductChooser &&
                workspace == MailWorkspace.ADMIN && adminAuthenticated &&
                AdminFastResumePolicy.allowed(
                    adminLastServerVerifiedAtMs, now, now, deviceLocked)
            if (canOfferFastAdminReturn && adminDeviceAvailable() &&
                !adminBusy && !adminPasskeyBusy && !adminPasskeyProbeBusy) {
                // Never extend an existing background window on repeated onStop.
                if (adminBriefAwayAtMs == 0L) {
                    adminBriefAwayAtMs = now
                    adminBriefAwayHandler.postDelayed(adminBriefAwayExpiry,
                        AdminFastResumePolicy.MAX_AWAY_MS)
                }
                browser?.onPause()
                browser?.pauseTimers()
            } else {
                lock()
                if (canOfferFastAdminReturn) {
                    // Fallback requires device biometric and fresh server status.
                    adminFastResumeBackgroundAtMs = now
                }
            }
        }
        // Persist the website's first-party HttpOnly session cookies even if
        // Android later kills the process. This does not share cookies with
        // the user's ordinary browser or bypass server expiry/revocation.
        CookieManager.getInstance().flush()
        super.onStop()
    }

    private fun showMailNotification(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(
            this, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notice = Notification.Builder(this, notificationChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Orbit Mail · 收到新邮件")
            .setContentText("请解锁应用查看，通知不会显示邮件地址、正文或验证码。")
            .setContentIntent(pi)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(1002, notice)
        return true
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            notificationChannelId, "Orbit 邮件提醒", NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "隐藏正文和验证码的邮件到达提醒"
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    private fun requestTestNotification() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        sendTestNotification()
    }

    private fun sendTestNotification() {
        // A visible test proves system permission and notification channel only.
        // It does not claim that server push or new-mail detection is connected.
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(
            this, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notice = Notification.Builder(this, notificationChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Orbit Mail · 通知测试")
            .setContentText("系统通知通道已就绪；新邮件后台推送仍需服务器端接入。")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(1001, notice)
        message = "已发送测试通知；它不是新邮件提醒。"
    }

    override fun onDestroy() {
        clearAdminBriefAway()
        closeRepi()
        repiIo.shutdownNow()
        repiNetworkIo.shutdownNow()
        unregisterReceiver(adminScreenOffReceiver)
        adminPasskeyGeneration.incrementAndGet()
        nativeAdminPasskeys.cancel()
        cancelAdminPasswordCredentialAction()
        adminGeneration.incrementAndGet()
        nativeAdminClient.invalidatePendingResponses()
        accountOverviewGeneration.incrementAndGet()
        accountOverviewClient.invalidate()
        accountOverviewIo.shutdownNow()
        avenqirStatusIo.shutdownNow()
        adminIo.shutdownNow()
        adminReadIo.shutdownNow()
        invalidateTransferReceive()
        nativeTransferIo.shutdownNow()
        nativeReadIo.shutdownNow()
        privateMailGeneration.incrementAndGet()
        privateMailClient.invalidate()
        privateMailIo.shutdownNow()
        glyphGeneration.incrementAndGet()
        glyphClient.invalidate()
        glyphIo.shutdownNow()
        nativeRequestGeneration.incrementAndGet()
        ordinaryReadGeneration.incrementAndGet()
        nativeIo.shutdownNow()
        cancelWebFileSelection()
        documentPickerOutstanding = false
        nativeInbox = null
        pickerPending = false
        pickerLaunchedAtMs = 0
        // onDestroy is final disposal; it must not touch account authorization.
        disposeRetainedBrowsers(sectionBrowsers.keys.toSet())
        adminFastResumeBackgroundAtMs = 0L
        adminLastServerVerifiedAtMs = 0L
        super.onDestroy()
    }
}
