package de.kango99w.orbitadmin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** Deliberately separate protected credential surface. Inputs are never saved. */
@Composable
internal fun RepiPrivatePanel(state:RepiApiUi,onBack:()->Unit,onLogin:(String,String,Boolean)->Unit,
    onQuota:()->Unit,onResearch:(List<String>,Int)->Unit,onTokenResearch:(Int)->Unit,onSecResearch:()->Unit,onCpuResults:()->Unit,onLogout:()->Unit,
    password:String,onPassword:(String)->Unit,vaultBusy:Boolean,vaultNotice:String,onChooseVault:()->Unit,onJob:(String?,String?,RepiSimulationCosts?)->Unit,onJobReport:()->Unit,onJobHistory:()->Unit,onReadJob:(String)->Unit,onUploadDataset:()->Unit,onAuto:(Boolean?)->Unit,onCampaign:()->Unit,onHistoryBudget:()->Unit,onOfflineStatus:()->Unit,importedOffline:RepiOfflineResearchStatus?,onImportOffline:()->Unit,onClearImported:()->Unit,foreground:Boolean,trustExpiry:Long?,onEnrollTrust:()->Unit,onTrustedLogin:()->Unit,onRevokeTrust:()->Unit,onForgetTrust:()->Unit,onStress:()->Unit={},onPasskey:(Boolean)->Unit={},importedBybit:BybitResearchSnapshot?=null,onClearBybit:()->Unit={}){
    var savePassword by remember{mutableStateOf(false)}
    var trustConfirm by remember{mutableStateOf(false)}
    var forgetConfirm by remember{mutableStateOf(false)}
    var reauth by remember{mutableStateOf(false)}
    var fullLogin by remember{mutableStateOf(false)}
    var pendingJob by remember{mutableStateOf<String?>(null)}
    var fee by remember{mutableStateOf("20")}
    var slip by remember{mutableStateOf("10")}
    var minimum by remember{mutableStateOf("100")}
    var confirmUpload by remember{mutableStateOf(false)}
    var confirmAuto by remember{mutableStateOf(false)}
    var autoRefresh by remember{mutableStateOf(true)}
    var historyExpanded by remember{mutableStateOf(false)}
    var historyPage by remember{mutableStateOf(0)}
    var selectedTab by remember{mutableStateOf(0)}
    var automationExpanded by remember{mutableStateOf(false)}
    var datasetExpanded by remember{mutableStateOf(false)}
    var securityExpanded by remember{mutableStateOf(false)}
    var advancedMarket by remember{mutableStateOf(false)}
    var reservedExpanded by remember{mutableStateOf(false)}
    var syncExpanded by remember{mutableStateOf(false)}
    val scroll=rememberScrollState()
    val busy=state.busy||vaultBusy
    var totp by remember{mutableStateOf("")}
    var symbols by remember{mutableStateOf(setOf("NVDA"))}
    var interval by remember{mutableStateOf(5)}
    var tokenSource by remember{mutableStateOf(false)}
    var tokenInterval by remember{mutableStateOf(15)}
    LaunchedEffect(state.signedIn,state.job?.id,state.job?.state,busy,autoRefresh,selectedTab,foreground,reauth){
        if(selectedTab==1&&autoRefresh&&state.signedIn&&state.job?.active==true&&!busy&&foreground&&!reauth){
            kotlinx.coroutines.delay(3000)
            onJob(null,null,null)
        }
    }
    var refreshResults by remember{mutableStateOf(true)}
    var firstResultRead by remember(selectedTab,state.signedIn,reauth,foreground,refreshResults){mutableStateOf(true)}
    val resultCadence=remember(selectedTab,state.signedIn,reauth,foreground,refreshResults,state.offlineCheckedAt){
        ResultCadence(android.os.SystemClock.elapsedRealtime())
    }
    val readResults by rememberUpdatedState(onOfflineStatus)
    LaunchedEffect(state.signedIn,selectedTab,reauth,foreground,refreshResults,busy,state.offlineError,resultCadence){
        if(state.signedIn&&selectedTab==0&&!reauth&&foreground&&refreshResults&&!busy){
            while(true){
                val period=if(firstResultRead)350L else if(state.offlineError!=null)300_000L else 60_000L
                kotlinx.coroutines.delay(resultCadence.remaining(android.os.SystemClock.elapsedRealtime(),period))
                firstResultRead=false
                resultCadence.sent(android.os.SystemClock.elapsedRealtime())
                readResults()
            }
        }
    }
    var stressAttempted by remember(state.offlineStatus?.observed,state.signedIn){mutableStateOf(false)}
    LaunchedEffect(state.signedIn,state.offlineStatus?.observed,selectedTab,foreground,busy,reauth,refreshResults){
        if(state.signedIn&&state.offlineStatus!=null&&selectedTab==0&&foreground&&!busy&&!reauth&&refreshResults&&!stressAttempted){
            kotlinx.coroutines.delay(700)
            stressAttempted=true
            onStress()
        }
    }
    var jobInitialRead by remember(selectedTab,state.signedIn,foreground,reauth){mutableStateOf(false)}
    LaunchedEffect(selectedTab,state.signedIn,foreground,reauth,busy,jobInitialRead){
        if(selectedTab==1&&state.signedIn&&foreground&&!reauth&&!busy&&!jobInitialRead){
            kotlinx.coroutines.delay(400);jobInitialRead=true;onJob(null,null,null)
        }
    }
    LaunchedEffect(selectedTab){scroll.scrollTo(0)}
    if(trustConfirm)AlertDialog(onDismissRequest={trustConfirm=false},title={Text("信任此私人设备7天？")},text={Text("仅近期密码+动态码认证后登记。密钥由本机Android Keystore保存；不保存动态码或会话Cookie。到期不自动延长。")},confirmButton={TextButton(enabled=!busy,onClick={trustConfirm=false;onEnrollTrust()}){Text("确认登记")}},dismissButton={TextButton(onClick={trustConfirm=false}){Text("取消")}})
    if(forgetConfirm)AlertDialog(onDismissRequest={forgetConfirm=false},title={Text("清除本机设备凭据？")},text={Text("本机将无法使用该密钥；不代表服务器已撤销登记。可在完整认证后管理服务器设备。")},confirmButton={TextButton(onClick={forgetConfirm=false;onForgetTrust()}){Text("清除")}},dismissButton={TextButton(onClick={forgetConfirm=false}){Text("取消")}})
    BackHandler{onBack()}
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
        .imePadding().padding(horizontal=12.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
            TextButton(onClick=onBack){Text("返回")}
            Column(Modifier.weight(1f)){
                Text("研究工作台",style=MaterialTheme.typography.titleLarge)
                Text(if(state.signedIn)"私人会话 · 历史模拟研究" else "独立私人服务 · 登录后查看",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if(state.configured&&state.signedIn&&!reauth){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                listOf("成果","训练","行情","设置").forEachIndexed{i,label->
                    FilterChip(selected=selectedTab==i,onClick={selectedTab=i},label={Text(label,maxLines=1)},modifier=Modifier.weight(1f))
                }
            }
            Text("历史模拟研究 · 真实交易禁用",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        HorizontalDivider()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(bottom=12.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)){
        if(state.message.isNotBlank())Text(if(state.message.contains("REPI_LOGIN_REJECTED")) "认证未通过，请核对密码和动态验证码；已有会话仍需服务器核验。" else state.message,style=MaterialTheme.typography.bodySmall)
        if(vaultNotice.isNotBlank())Text(vaultNotice)
        if(!state.configured){
            Text("尚未配置已批准的私人服务地址。离线报告仍可使用。")
        }else if(!state.signedIn||reauth){
            if(reauth&&state.signedIn)Text("重新完整认证 · 保留现有普通会话直至提交",style=MaterialTheme.typography.titleMedium)
            if(!state.signedIn)Button(enabled=!busy,onClick={onPasskey(false)},modifier=Modifier.fillMaxWidth()){Text("使用通行密钥登录")}
            if(!state.signedIn&&trustExpiry!=null&&trustExpiry>java.time.Instant.now().epochSecond){
                Button(enabled=!busy,onClick=onTrustedLogin,modifier=Modifier.fillMaxWidth()){Text("使用可信设备登录")}
                Text("本机登记到期："+java.time.Instant.ofEpochSecond(trustExpiry).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")),style=MaterialTheme.typography.labelSmall)
                TextButton(enabled=!busy,onClick={fullLogin=!fullLogin}){Text(if(fullLogin)"收起密码登录" else "改用密码与动态码")}
                if(fullLogin)TextButton(enabled=!busy,onClick={forgetConfirm=true}){Text("清除本机设备凭据")}
            }
            if(reauth||trustExpiry==null||trustExpiry<=java.time.Instant.now().epochSecond||fullLogin){
            if(!state.signedIn)OutlinedButton(enabled=!busy,onClick=onChooseVault,modifier=Modifier.fillMaxWidth()){Text("从系统密码箱选择 REPI 密码")}
            OutlinedTextField(value=password,onValueChange={onPassword(it.take(1024))},label={Text("REPI 独立密码")},
                singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth())
            OutlinedTextField(value=totp,onValueChange={totp=it.filter{c->c in '0'..'9'}.take(6)},label={Text("六位动态验证码")},
                singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth())
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                Checkbox(checked=savePassword,onCheckedChange={savePassword=it},enabled=!busy)
                Text("验证成功后保存密码到系统密码箱（不保存动态验证码）")
            }
            Button(enabled=!busy&&password.isNotBlank()&&totp.length==6,onClick={
                onLogin(password,totp,savePassword);onPassword("");totp="";savePassword=false;reauth=false
            }){Text(if(reauth)"重新验证" else "登录并检查额度")}
            }
            if(reauth&&state.signedIn)TextButton(enabled=!busy,onClick={reauth=false;onPassword("");totp="";savePassword=false}){Text("取消重新验证")}
        }else{
            val job=state.job
            if(state.message.contains("RECENT_OWNER_VERIFICATION_REQUIRED")||state.message.contains("REPI_LOGIN_REJECTED")){
                Text("敏感操作需要近期完整认证；普通研究会话仍需服务器核验。",style=MaterialTheme.typography.bodySmall)
                TextButton(enabled=!busy,onClick={reauth=true}){Text("重新验证")}
            }
            if(selectedTab==0){
                OrbitSectionHeader("成果同步设置",syncExpanded,{syncExpanded=!syncExpanded},subtitle=if(refreshResults)"自动 · 前台" else "手动")
                if(syncExpanded){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text("自动同步成果",style=MaterialTheme.typography.titleSmall)
                        Text("仅前台 · 正常60秒 / 失败5分钟",style=MaterialTheme.typography.labelSmall)
                    }
                    Switch(checked=refreshResults,onCheckedChange={refreshResults=it})
                }
                }
                RepiOfflineResearchPanel(state.offlineStatus,busy,onOfflineStatus,importedOffline,onImportOffline,onClearImported,state.offlineCheckedAt,state.offlineError)
                RepiStressPanel(state.costStress,state.offlineStatus,busy,onStress)
                RepiCampaignPanel(state.campaign,busy,onCampaign,foreground=foreground,readError=state.campaignError,checkedAt=state.campaignCheckedAt)
                BybitForwardPanel(state.forward,state.forwardFailed)
                if(state.bybitReceipt!=null){
                    BybitLocalResearchPanel(state.bybitReceipt,busy,onImportOffline,onClearBybit,
                        fromHost=true,syncFailed=state.bybitSyncFailed)
                }else if(state.bybitSyncFailed){
                    Text("Bybit 主机成果未核实",style=MaterialTheme.typography.bodySmall)
                }
                if(state.bybitReceipt==null || importedBybit!=null)
                    BybitLocalResearchPanel(importedBybit,busy,onImportOffline,onClearBybit)
            }
            if(selectedTab==1){
            Card(Modifier.fillMaxWidth()){
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    Text("离线研究批次",style=MaterialTheme.typography.titleMedium)
                    Text(state.offlineStatus?.let{"${it.completed}/${it.planned} 项 · ${it.bars} 根 · ${it.assetFolds} 个测试折"}?:"尚未取得主机离线成果",style=MaterialTheme.typography.bodyMedium)
                    Text("主机定时批次独立运行；此处只读回执，不代表实时进程。独立验证窗口仍为0。",style=MaterialTheme.typography.labelSmall)
                    TextButton(enabled=!busy,onClick=onOfflineStatus){Text("读取批次成果")}
                }
            }
            Text("私人服务手动训练",style=MaterialTheme.typography.titleMedium)
            Text("仅固定研究任务；使用已确认上传的数据集或管理员准备的数据集。关闭页面不会停止主机任务。",style=MaterialTheme.typography.bodySmall)
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                Switch(checked=autoRefresh,onCheckedChange={autoRefresh=it},enabled=!busy)
                Text("执行中自动刷新（仅当前页面）",Modifier.padding(start=8.dp))
            }
            OutlinedButton(enabled=!busy,onClick={onJob(null,null,null)},modifier=Modifier.fillMaxWidth()){Text("查询训练任务状态")}
            if(job!=null){
                val status=when(job.state){"IDLE"->"空闲";"QUEUED"->"等待";"RUNNING"->"执行中";"CANCELLING"->"取消处理中";"CANCELLED"->"已取消";"FAILED"->"失败";else->"完成"}
                Text("任务：$status · "+if(job.mode=="SMOKE")"合成验收" else if(job.mode=="HISTORY")"历史研究" else "—")
                job.costs?.let{Text(it.display(),style=MaterialTheme.typography.bodySmall)}
                if(job.error.isNotBlank())Text(if(job.error=="SERVICE_RESTARTED")"主机重启中断任务，未自动重跑。" else "任务错误："+job.error,color=MaterialTheme.colorScheme.error)
                if(job.active){Text("阶段："+job.phase)
                    if(job.total>0){LinearProgressIndicator(progress={job.done.toFloat()/job.total},modifier=Modifier.fillMaxWidth());Text("已完成 ${job.done}/${job.total} 轮")}
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton(enabled=!busy&&job.state!="CANCELLING",onClick={onJob(null,job.id,null)},modifier=Modifier.fillMaxWidth()){Text("请求取消任务")}
                }else{
                    if(job.state=="SUCCEEDED"){
                        Text("${job.bars} 根 · ${job.folds}轮 · ${job.elapsedMs}ms")
                        if(job.mode=="SMOKE")Text("合成数据验收，不代表投资收益。")
                        if(job.report!=null)OutlinedButton(enabled=!busy,onClick=onJobReport,modifier=Modifier.fillMaxWidth()){Text("查看历史训练报告")}
                    }
                    Button(enabled=!busy,onClick={pendingJob="SMOKE"},modifier=Modifier.fillMaxWidth()){Text("启动主机模型验收")}
                    OutlinedButton(enabled=!busy,onClick={pendingJob="HISTORY"},modifier=Modifier.fillMaxWidth()){Text("启动历史数据训练")}
                }
            }else Text("先查询主机状态，再提交新任务。")
            HorizontalDivider()
            val automation=state.automation
            OrbitSectionHeader("自动历史研究",automationExpanded,{automationExpanded=!automationExpanded},subtitle=when{automation==null->"未查询";!automation.available->"不可用";automation.enabled->"已开启";else->"已暂停"})
            if(automationExpanded){
            Text(when{automation==null->"尚未查询主机自动研究状态";!automation.available->"主机尚未配置自动研究";automation.enabled->"已开启：仅新数据，24小时最多 ${automation.dailyLimit} 次";else->"已暂停"})
            automation?.let{
                Text(it.costs.display(),style=MaterialTheme.typography.bodySmall)
                Text("最短间隔 ${it.intervalSeconds/3600} 小时 · 近24小时 ${it.startedLast24h}/${it.dailyLimit} 次",style=MaterialTheme.typography.bodySmall)
                it.lastStartedAt?.let{at->Text("上次自动任务："+java.time.Instant.ofEpochSecond(at),style=MaterialTheme.typography.bodySmall)}
                val q=it.queue
                if(q==null)Text("库存与待训练队列：主机尚未提供回执",style=MaterialTheme.typography.bodySmall)
                else{
                    val label=when(q.state){
                        "UNAVAILABLE"->"不可用";"PAUSED"->"已暂停";"COLLECTING"->"采集中";"BUSY"->"训练执行中";"HISTORY_FULL"->"历史任务容量已满";"WAITING_DATA"->"等待新数据";"COOLDOWN"->"等待调度间隔";else->"可调度"
                    }
                    Text("库存 ${q.datasets} · 待训练 ${q.pending} · $label",style=MaterialTheme.typography.titleSmall)
                    Text("自动训练累计：成功 ${q.succeeded} · 失败 ${q.failed} · 取消 ${q.cancelled}",style=MaterialTheme.typography.bodySmall)
                    q.nextEligibleAt?.let{at->Text("下一次可调度（非保证启动）："+java.time.Instant.ofEpochSecond(at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")),style=MaterialTheme.typography.bodySmall)}
                }
            }
            OutlinedButton(enabled=!busy,onClick={onAuto(null)},modifier=Modifier.fillMaxWidth()){Text("查询自动研究状态")}
            if(automation?.available==true){
                Button(enabled=!busy,onClick={if(automation.enabled)onAuto(false) else confirmAuto=true},modifier=Modifier.fillMaxWidth()){
                    Text(if(automation.enabled)"暂停自动研究" else "开启自动研究")
                }
            }
            }
            if(confirmAuto)AlertDialog(onDismissRequest={confirmAuto=false},title={Text("确认开启主机自动研究？")},
                text={Text("主机按显示的频率上限训练未研究的数据集，使用固定模拟成本；无新数据时保持空闲。退出APP后仍可执行。不会自动抓取行情、交易或切换策略。暂停只阻止未来任务。")},
                confirmButton={TextButton(enabled=!busy,onClick={confirmAuto=false;onAuto(true)}){Text("开启")}},
                dismissButton={TextButton(onClick={confirmAuto=false}){Text("取消")}})
            OrbitSectionHeader("数据集与导入",datasetExpanded,{datasetExpanded=!datasetExpanded},subtitle=state.dataset?.let{"已确认 "+it.bars+" 根"}?:"按需导入")
            if(datasetExpanded){
            OutlinedButton(enabled=!busy,onClick={confirmUpload=true},modifier=Modifier.fillMaxWidth()){Text("导入历史数据集到主机")}
            state.dataset?.let{d->
                Text("已确认：NVDAXUSDT · ${d.bars} 根 · ${d.period/60}分钟")
                Text("来源未独立验证 · SHA-256 "+d.id.take(16),style=MaterialTheme.typography.bodySmall)
            }
            }
            if(confirmUpload)AlertDialog(onDismissRequest={confirmUpload=false},title={Text("上传历史行情文件？")},text={Text("仅上传你有权使用的 NVDAXUSDT 独立历史 JSON，最多384 KiB。文件保存在私人主机，若已开启自动研究，后续可能由主机调度训练。不上传截图、账户记录或密钥。")},confirmButton={TextButton(onClick={confirmUpload=false;onUploadDataset()}){Text("选择文件")}},dismissButton={TextButton(onClick={confirmUpload=false}){Text("取消")}})
            OutlinedButton(enabled=!busy,onClick={historyExpanded=!historyExpanded;if(historyExpanded){historyPage=0;onJobHistory()}},modifier=Modifier.fillMaxWidth()){Text(if(historyExpanded)"收起历史任务" else "查看历史任务")}
            if(historyExpanded){
                val history=state.jobHistory
                if(history==null)Text("尚未获取历史任务")
                else if(history.isEmpty())Text("暂无历史任务")
                else {
                    val pages=history.chunked(6)
                    val index=historyPage.coerceIn(0,pages.lastIndex)
                    pages[index].forEach{old->
                    Text("${old.mode} · ${old.state} · "+java.time.Instant.ofEpochSecond(old.createdAt),style=MaterialTheme.typography.bodySmall)
                    if(old.state=="SUCCEEDED"&&old.mode=="HISTORY")TextButton(enabled=!busy,onClick={onReadJob(old.id)}){Text("查看该次报告")}
                    }
                    RepiPageControls(index,pages.size){historyPage=it}
                }
            }
            pendingJob?.let{mode->
                val costs=runCatching{RepiSimulationCosts(fee.toInt(),slip.toInt(),minimum.toInt())}.getOrNull()
                AlertDialog(onDismissRequest={pendingJob=null},title={Text("确认提交研究任务？")},
                    text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                        if(mode=="SMOKE")Text("使用合成数据执行有限CPU验收。")
                        else{
                            Text(if(state.dataset!=null)"使用刚确认的上传数据集" else "使用服务器已配置历史数据")
                            Text("模拟成本假设，不代表账户真实费率。1 bps = 0.01%。")
                            OutlinedTextField(value=fee,onValueChange={fee=it.filter{c->c in '0'..'9'}.take(4)},label={Text("单边费用（bps）")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                            OutlinedTextField(value=slip,onValueChange={slip=it.filter{c->c in '0'..'9'}.take(4)},label={Text("滑点（bps）")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                            OutlinedTextField(value=minimum,onValueChange={minimum=it.filter{c->c in '0'..'9'}.take(4)},label={Text("最小成交额（美分）")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                            Text(costs?.display()?:"各项需为0～1000的整数。")
                        }
                        Text("仅模拟研究，不自动交易。")
                    }},confirmButton={TextButton(enabled=!busy&&(mode=="SMOKE"||costs!=null),onClick={pendingJob=null;onJob(mode,null,if(mode=="HISTORY")costs else null)}){Text("确认提交")}},dismissButton={TextButton(onClick={pendingJob=null}){Text("取消")}})
            }
            }
            if(selectedTab==2){
            RepiCostCalculatorPanel()
            Text(state.quota?.display()?:"额度未知，查询前必须重新核查")
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=!tokenSource,enabled=!busy,onClick={tokenSource=false},label={Text("美股原股 USD")})
                FilterChip(selected=tokenSource,enabled=!busy,onClick={tokenSource=true},label={Text("xStocks USDT")})
            }
            if(tokenSource){
                Text("Bybit 公共现货研究 · NVDAX 等预设标的")
                Text("此入口仅查询公共现货研究报告。账户持仓、成交与手续费查询及51标的历史训练监控尚未接入此客户端；不将服务器单次验收显示为已连接账户。",style=MaterialTheme.typography.bodySmall)
                Text("与 NVDA 原股价格不同；公共列表状态不代表你的账户可交易。访问拒绝时直接停止，不使用其他来源替代。",style=MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    listOf(5,15,30,60,240).forEach{i->FilterChip(selected=i==tokenInterval,enabled=!busy,onClick={tokenInterval=i},label={Text("${i}m")})}
                }
                Button(enabled=!busy,onClick={onTokenResearch(tokenInterval)},modifier=Modifier.fillMaxWidth()){Text("查询代币现货研究报告")}
            }else{
            Text("选择原股（USD）",style=MaterialTheme.typography.titleMedium)
            for(group in RepiNativeApi.SYMBOLS.chunked(4)){
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    group.forEach{s->FilterChip(selected=s in symbols,enabled=!busy,onClick={
                        symbols=if(s in symbols)symbols-s else symbols+s
                    },label={Text(s)})}
                }
            }
            Text("已收盘 K 线周期")
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                listOf(1,5,15,30,60).forEach{i->FilterChip(selected=i==interval,enabled=!busy,onClick={interval=i},label={Text("${i}m")})}
            }
            Button(enabled=!busy&&symbols.isNotEmpty(),onClick={onResearch(RepiNativeApi.SYMBOLS.filter{it in symbols},interval)},modifier=Modifier.fillMaxWidth()){
                Text("一键获取行情并分析")
            }
            }
            Text("原股查询先核查额度；代币查询使用独立公共接口。每次仅提交一次请求，不持续轮询。报告仅保存于本次解锁会话。",style=MaterialTheme.typography.bodySmall)
            OrbitSectionHeader("公告与高级报告",advancedMarket,{advancedMarket=!advancedMarket})
            if(advancedMarket){
            OutlinedButton(enabled=!busy,onClick=onSecResearch,modifier=Modifier.fillMaxWidth()){Text("查询 NVDA 官方 SEC 公告")}
            Text("独立查询公告元数据，不消耗原股行情额度；不等于公告内容审计。",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(enabled=!busy,onClick=onCpuResults,modifier=Modifier.fillMaxWidth()){Text("拉取主机最新训练结果")}
            Text("仅读取已完成的 CPU 滚动验证结果，不启动训练、不调用行情API。",style=MaterialTheme.typography.bodySmall)
            }
            }
            if(selectedTab==3){
                OrbitSectionHeader("自动化（预留）",reservedExpanded,{reservedExpanded=!reservedExpanded},subtitle="仅研究规划")
                if(reservedExpanded)RepiAutomationReservedPanel()
                Text("历史数据额度 · Market History",style=MaterialTheme.typography.titleMedium)
                OutlinedButton(enabled=!busy,onClick=onHistoryBudget,modifier=Modifier.fillMaxWidth()){Text("刷新月度额度与数据库存")}
                state.historyBudget?.let{ h->
                    Text(h.month+" UTC · "+h.state,style=MaterialTheme.typography.bodySmall)
                    Text("主机状态观测："+(h.observedAt?.let{java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"))}?:"未知"),style=MaterialTheme.typography.bodySmall)
                    Text("状态读取不等于供应商实时余额；以已记录回执为准。",style=MaterialTheme.typography.bodySmall)
                    Text("月度预扣："+(h.reserved?.toString()?:"—")+" / 200000")
                    if(h.reserved!=null)LinearProgressIndicator(progress={h.reserved/200000f},modifier=Modifier.fillMaxWidth())
                    Text("今日预扣："+(h.daily?.toString()?:"—")+" / 16000")
                    Text("上次免费余额："+(h.free?.toString()?:"—")+" · 保留50000")
                    Text("历史窗口："+(h.completed?.toString()?:"—")+" / 159 · "+(h.bars?.toString()?:"—")+" 根")
                    Text("剩余计划最大预扣："+(h.pendingBudget?.toString()?:"—"))
                    Text("历史库存汇总更新时间："+(h.receipt?.let{java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"))}?:"—"),style=MaterialTheme.typography.bodySmall)
                } ?: Text("尚未取得有效主机回执；需部署支持此接口的后端。",style=MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Text("行情请求额度",style=MaterialTheme.typography.titleMedium)
                Text(state.quota?.display()?:"尚未查询行情请求额度")
                Text("此处为原行情服务请求数估计，不是 Market History 每月 K 线用量。",style=MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled=!busy,onClick=onQuota,modifier=Modifier.fillMaxWidth()){Text("刷新行情请求额度")}
                HorizontalDivider()
                OrbitSectionHeader("账户与安全",securityExpanded,{securityExpanded=!securityExpanded},subtitle=if(trustExpiry==null)"未登记可信设备" else "本机已有可信设备")
                if(securityExpanded){
                OutlinedButton(enabled=!busy,onClick={onPasskey(true)},modifier=Modifier.fillMaxWidth()){Text("登记 REPI 通行密钥")}
                if(trustExpiry==null)TextButton(enabled=!busy,onClick={trustConfirm=true}){Text("信任此私人设备 · 7天")}
                else TextButton(enabled=!busy,onClick=onRevokeTrust){Text("撤销本机可信设备（需近期完整认证）")}
                Text("当前服务会话受服务器有效期和本机解锁控制；密码箱不等同于可信设备。",style=MaterialTheme.typography.bodySmall)
                TextButton(enabled=!busy,onClick={reauth=true}){Text("重新完整认证")}
                TextButton(enabled=!busy,onClick=onLogout){Text("退出私人服务")}
                }
            }
        }
        }
    }
}
