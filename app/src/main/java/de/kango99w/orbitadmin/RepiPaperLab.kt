package de.kango99w.orbitadmin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.util.Locale
import kotlin.math.sin

@Composable
internal fun RepiPaperLab(report:RepiReport?,runs:List<RepiPaperRun>,onRecord:(RepiPaperRun)->Unit,onExport:(String)->Unit,onClear:()->Unit,control:RepiPaperControl,onReview:(RepiPaperRun)->Unit,onPromote:()->Unit,onRollback:(Int)->Unit,checkpoints:List<RepiPaperCheckpoint>,onImportCheckpoint:()->Unit,onRestoreCheckpoint:(RepiPaperCheckpoint)->Unit,onDismissCheckpoint:()->Unit){
    val rows=report?.rows?.filter{it.paperBars.size>=19}.orEmpty()
    var demo by remember(report){mutableStateOf(true)}
    var symbol by remember(report){mutableStateOf(rows.firstOrNull()?.symbol)}
    var capital by remember{mutableStateOf("10")}
    var fee by remember{mutableStateOf("")}
    var slip by remember{mutableStateOf("")}
    var minimum by remember{mutableStateOf("")}
    var result by remember{mutableStateOf<RepiPaperEngine.Result?>(null)}
    var error by remember{mutableStateOf("")}
    fun reset(){result=null;error=""}
    var confirm by remember{mutableStateOf<Int?>(null)}
    var importedChoice by remember(checkpoints){mutableStateOf<RepiPaperCheckpoint?>(checkpoints.firstOrNull{it.wasActive})}
    LaunchedEffect(control.active.id){reset()}
    if(checkpoints.isNotEmpty())AlertDialog(onDismissRequest=onDismissCheckpoint,title={Text("选择导入的策略回退点")},text={
        Column{
            Text("文件不是签名认证凭证；只恢复合法EMA参数，不导入历史审核通过状态、账户或交易授权。")
            checkpoints.forEach{c->Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                RadioButton(selected=importedChoice==c,onClick={importedChoice=c})
                Text("R${c.id} · EMA${c.fast}/14"+if(c.wasActive)" · 文件中当前" else "")
            }}
        }
    },confirmButton={TextButton(enabled=importedChoice!=null&&control.revisions.size<12,onClick={importedChoice?.let(onRestoreCheckpoint)}){Text("确认恢复参数")}},dismissButton={TextButton(onClick=onDismissCheckpoint){Text("取消")}})
    confirm?.let{id->AlertDialog(onDismissRequest={confirm=null},title={Text(if(id==0)"确认切换模拟候选？" else "确认回退策略？")},text={Text("只变更下一次模拟的参数。历史成交和结果不会被重写；不会启用实盘。")},confirmButton={TextButton(onClick={confirm=null;if(id==0)onPromote() else onRollback(id)}){Text("确认")}},dismissButton={TextButton(onClick={confirm=null}){Text("取消")}})}
    fun fmt(v:Double)=String.format(Locale.ROOT,"%.4f",v)
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("自动策略 · 离线模拟",style=MaterialTheme.typography.titleMedium)
            Text("一次导入或查询后，本地逐时点释放有限窗口；不需要反复拉行情。原始采集时间仅作来源记录，属于回溯模拟而非已验证历史发布时间。资金完全虚拟。不会连接账户、借币、下单、自动充值或在后台持续运行。")
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=demo,onClick={demo=true;reset()},label={Text("合成数据")})
                FilterChip(selected=!demo,enabled=rows.isNotEmpty(),onClick={demo=false;reset()},label={Text("报告数据")})
            }
            if(!demo)Row(Modifier.horizontalScroll(rememberScrollState())){
                rows.forEach{r->FilterChip(selected=symbol==r.symbol,onClick={symbol=r.symbol;reset()},label={Text(r.symbol+" · "+r.paperBars.size+"根")})}
            }
            PaperInput("虚拟初始资金（报价币）",capital){capital=it;reset()}
            PaperInput("单边手续费 %（假设）",fee){fee=it;reset()}
            PaperInput("单边不利滑点 %（假设）",slip){slip=it;reset()}
            PaperInput("最小成交金额（假设）",minimum){minimum=it;reset()}
            Text("当前模拟策略 R${control.active.id} · EMA${control.active.fast}/14；仅观察最近60根已收盘K线，信号延迟一完整K线；最大回撤达到20%后锁定停止新买入，尝试下一根开盘退出。跳空或低于最小成交金额可能使亏损更大或残留持仓。")
            Button(onClick={
                reset()
                try{
                    val bars=if(demo)List(240){i->
                        val c=100+i*0.025+sin(i/9.0)*6+sin(i/31.0)*7
                        val o=c+kotlin.math.cos(i.toDouble())*0.3
                        RepiCandle(Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i*900L),o,maxOf(o,c)+0.2,minOf(o,c)-0.2,c,100.0)
                    }else rows.firstOrNull{it.symbol==symbol}?.paperBars?:throw IllegalArgumentException()
                    val cfg=RepiPaperEngine.Config(initial=capital.toDouble(),fast=control.active.fast,feePct=fee.toDouble(),slippagePct=slip.toDouble(),minimumNotional=minimum.toDouble())
                    val r=RepiPaperEngine.run(bars,cfg)
                    val mode=if(demo)"SYNTHETIC" else report?.mode?:"UNKNOWN"
                    val source=if(demo)"REPI synthetic fixture v1" else report?.source?:"UNKNOWN"
                    val code=if(demo)"DEMO" else symbol?:"UNKNOWN"
                    val currency=if(demo)"VIRTUAL" else if(source.startsWith("Bybit V5 public spot API"))"USDT"
                        else rows.firstOrNull{it.symbol==symbol}?.instrument?.split(" · ")?.getOrNull(1)?:"UNKNOWN"
                    onRecord(RepiPaperRun(mode,source,code,currency,bars.toList(),cfg,r,revision=control.active.id))
                    result=r
                }catch(_:Exception){error="参数无效或K线不足/不连续，请核对。"}
            },modifier=Modifier.fillMaxWidth()){Text("运行一次模拟自动买卖")}
            if(runs.isNotEmpty()){
                HorizontalDivider()
                Text("本次解锁会话的模拟结果 · ${runs.size}/6",style=MaterialTheme.typography.titleMedium)
                Text("结果仅保存在内存；主动导出可留存JSON并交给其他工具复算。不会自动上传。")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick={
                        runCatching{RepiPaperRun.bundle(runs,control)}.onSuccess(onExport).onFailure{error="导出数据超出限制或无效"}
                    }){Text("导出结果")}
                    TextButton(onClick=onClear){Text("清空记录")}
                }
                OutlinedButton(onClick={
                    runCatching{RepiPaperRun.bundle(listOf(runs.first()),control)}.onSuccess(onExport).onFailure{error="单次结果超出限制或无效"}
                }){Text("仅导出最新一次")}
                Text("较长历史序列可能使批量导出超过768 KiB，使用单次导出。",style=MaterialTheme.typography.labelSmall)
                val newest=runs.first()
                Text("自动归纳",style=MaterialTheme.typography.titleMedium)
                RepiPaperSummary.summarize(newest).forEach{Text("• "+it)}
                OutlinedButton(enabled=newest.bars.size>=60&&newest.revision==control.active.id&&control.reviews.size<12&&control.reviews.none{it.dataId==newest.dataId},onClick={onReview(newest)},modifier=Modifier.fillMaxWidth()){Text("生成并评估升级候选")}
                Text("满足条件的模拟结果自动评估固定候选EMA5/14、7/14、9/14；前60%选择，后40%验证，同一数据在本会话仅评估一次。收益必须改善且回撤不扩大；已见数据及合成数据不能证明真实策略有效。")
                runs.forEachIndexed{i,run->
                    Text("#${i+1} ${run.symbol} · ${run.mode} · ${run.currency} · R${run.revision}")
                    Text("期末权益 "+fmt(run.result.mark)+" · 净变化 "+fmt(run.result.mark-run.result.initial)+" · 回撤 "+fmt(run.result.maxDrawdownPct)+"%")
                    Text("费率 ${run.config.feePct}% · 滑点 ${run.config.slippagePct}% · 数据 ${run.dataId.take(12)}")
                    if(i>0&&newest.comparable(run))Text("同一数据及初始资金：最新结果差 "+fmt(newest.result.mark-run.result.mark))
                    else if(i>0)Text("数据或初始资金不同，不作直接策略优劣比较。",style=MaterialTheme.typography.labelSmall)
                }
            }
            HorizontalDivider()
            Text("版本与回退点",style=MaterialTheme.typography.titleMedium)
            Text("R${control.active.id} · EMA${control.active.fast}/14 · 当前模拟参数")
            control.reviews.lastOrNull()?.let{r->
                Text("最近候选："+r.reason+" · "+r.mode)
                if(r.candidate!=null)Text("EMA${r.candidate}/14 · 训练差 "+fmt(r.trainDelta?:0.0)+" · 留出段差 "+fmt(r.validationDelta?:0.0)+" · 回撤差 "+fmt(r.validationDrawdownDelta?:0.0))
                Button(enabled=r.eligible&&r.base==control.active.id&&control.revisions.size<12,onClick={confirm=0}){Text("确认升级模拟策略")}
            }
            control.revisions.asReversed().forEach{rev->
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Text("R${rev.id} · EMA${rev.fast}/14",modifier=Modifier.weight(1f))
                    TextButton(enabled=rev.id!=control.active.id&&control.revisions.size<12,onClick={confirm=rev.id}){Text(if(rev.id==control.active.id)"当前" else "回退")}
                }
                Text(rev.reason.take(100),style=MaterialTheme.typography.labelSmall)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                OutlinedButton(onClick={onExport(control.checkpointBundle())}){Text("保存回退点")}
                OutlinedButton(onClick=onImportCheckpoint){Text("导入回退点")}
            }
            Text("最多12个版本/12次评估，达到上限停止追加；版本回退创建新记录。会话退出清除内存，主动导出后可跨会话恢复参数。")
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            result?.let{r->
                Text(if(demo)"合成数据结果" else "报告片段结果 · 非样本外验证")
                Text("期末估算权益 "+fmt(r.mark)+" · 净变化 "+fmt(r.mark-r.initial),style=MaterialTheme.typography.titleMedium)
                Text("可用虚拟现金 "+fmt(r.cash)+" · 残留虚拟数量 "+fmt(r.quantity))
                Text("最大收盘估算回撤 "+fmt(r.maxDrawdownPct)+"% · 手续费 "+fmt(r.fees))
                Text("成交 ${r.fills.size} 次 · 最小金额阻断 ${r.minimumBlocked} 次 · "+if(r.halted)"熔断锁定" else "未触发熔断")
                val strategyColor=MaterialTheme.colorScheme.primary
                val baseColor=MaterialTheme.colorScheme.outline
                Canvas(Modifier.fillMaxWidth().height(160.dp)){
                    val values=r.curve.flatMap{listOf(it.equity,it.baseline)}+r.initial
                    val lo=values.minOrNull()!!;val hi=values.maxOrNull()!!
                    val span=maxOf(hi-lo,0.0001)
                    fun y(v:Double)=size.height-((v-lo)/span).toFloat()*size.height
                    for(i in 1 until r.curve.size){
                        val x0=(i-1)*size.width/maxOf(1,r.curve.lastIndex)
                        val x1=i*size.width/maxOf(1,r.curve.lastIndex)
                        drawLine(strategyColor,Offset(x0,y(r.curve[i-1].equity)),Offset(x1,y(r.curve[i].equity)),2f)
                        drawLine(baseColor,Offset(x0,y(r.curve[i-1].baseline)),Offset(x1,y(r.curve[i].baseline)),2f)
                    }
                }
                Text("主色：策略估算权益 · 灰色：同区间持有基准；残余资产仅估值，不冒充已成交。")
                r.fills.takeLast(20).forEach{f->
                    Text(f.side+" · "+f.barEnd+" · "+fmt(f.quantity)+" @ "+fmt(f.price)+" · "+f.reason)
                }
                Text("最近20笔模拟成交；导出含每步可见截止时间、窗口长度及信号。不含真实盘口、停牌、数量步进、税费或账户权限。")
            }
        }
    }
}
@Composable
private fun PaperInput(label:String,value:String,onChange:(String)->Unit){
    OutlinedTextField(value=value,onValueChange={onChange(it.take(24))},label={Text(label)},singleLine=true,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
}
