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
internal fun RepiPaperLab(report:RepiReport?,runs:List<RepiPaperRun>,onRecord:(RepiPaperRun)->Unit,onExport:(String)->Unit,onClear:()->Unit){
    val rows=report?.rows?.filter{it.candles.size>=19}.orEmpty()
    var demo by remember(report){mutableStateOf(true)}
    var symbol by remember(report){mutableStateOf(rows.firstOrNull()?.symbol)}
    var capital by remember{mutableStateOf("10")}
    var fee by remember{mutableStateOf("")}
    var slip by remember{mutableStateOf("")}
    var minimum by remember{mutableStateOf("")}
    var result by remember{mutableStateOf<RepiPaperEngine.Result?>(null)}
    var error by remember{mutableStateOf("")}
    fun reset(){result=null;error=""}
    fun fmt(v:Double)=String.format(Locale.ROOT,"%.4f",v)
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("自动策略 · 离线模拟",style=MaterialTheme.typography.titleMedium)
            Text("只在历史数据上模拟自动买卖；资金完全虚拟。不会连接账户、借币、下单、自动充值或在后台持续运行。")
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=demo,onClick={demo=true;reset()},label={Text("合成数据")})
                FilterChip(selected=!demo,enabled=rows.isNotEmpty(),onClick={demo=false;reset()},label={Text("报告数据")})
            }
            if(!demo)Row(Modifier.horizontalScroll(rememberScrollState())){
                rows.forEach{r->FilterChip(selected=symbol==r.symbol,onClick={symbol=r.symbol;reset()},label={Text(r.symbol)})}
            }
            PaperInput("虚拟初始资金（报价币）",capital){capital=it;reset()}
            PaperInput("单边手续费 %（假设）",fee){fee=it;reset()}
            PaperInput("单边不利滑点 %（假设）",slip){slip=it;reset()}
            PaperInput("最小成交金额（假设）",minimum){minimum=it;reset()}
            Text("基准策略 EMA7/14；信号延迟一完整K线；最大回撤达到20%后锁定停止新买入，尝试下一根开盘退出。跳空或低于最小成交金额可能使亏损更大或残留持仓。")
            Button(onClick={
                reset()
                try{
                    val bars=if(demo)List(240){i->
                        val c=100+i*0.025+sin(i/9.0)*6+sin(i/31.0)*7
                        val o=c+kotlin.math.cos(i.toDouble())*0.3
                        RepiCandle(Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i*900L),o,maxOf(o,c)+0.2,minOf(o,c)-0.2,c,100.0)
                    }else rows.firstOrNull{it.symbol==symbol}?.candles?:throw IllegalArgumentException()
                    val cfg=RepiPaperEngine.Config(initial=capital.toDouble(),feePct=fee.toDouble(),slippagePct=slip.toDouble(),minimumNotional=minimum.toDouble())
                    val r=RepiPaperEngine.run(bars,cfg)
                    val mode=if(demo)"SYNTHETIC" else report?.mode?:"UNKNOWN"
                    val source=if(demo)"REPI synthetic fixture v1" else report?.source?:"UNKNOWN"
                    val code=if(demo)"DEMO" else symbol?:"UNKNOWN"
                    val currency=if(demo)"VIRTUAL" else if(source.startsWith("Bybit V5 public spot API"))"USDT"
                        else rows.firstOrNull{it.symbol==symbol}?.instrument?.split(" · ")?.getOrNull(1)?:"UNKNOWN"
                    onRecord(RepiPaperRun(mode,source,code,currency,bars.toList(),cfg,r))
                    result=r
                }catch(_:Exception){error="参数无效或K线不足/不连续，请核对。"}
            },modifier=Modifier.fillMaxWidth()){Text("运行一次模拟自动买卖")}
            if(runs.isNotEmpty()){
                HorizontalDivider()
                Text("本次解锁会话的模拟结果 · ${runs.size}/6",style=MaterialTheme.typography.titleMedium)
                Text("结果仅保存在内存；主动导出可留存JSON并交给其他工具复算。不会自动上传。")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick={
                        runCatching{RepiPaperRun.bundle(runs)}.onSuccess(onExport).onFailure{error="导出数据超出限制或无效"}
                    }){Text("导出结果")}
                    TextButton(onClick=onClear){Text("清空记录")}
                }
                val newest=runs.first()
                runs.forEachIndexed{i,run->
                    Text("#${i+1} ${run.symbol} · ${run.mode} · ${run.currency}")
                    Text("期末权益 "+fmt(run.result.mark)+" · 净变化 "+fmt(run.result.mark-run.result.initial)+" · 回撤 "+fmt(run.result.maxDrawdownPct)+"%")
                    Text("费率 ${run.config.feePct}% · 滑点 ${run.config.slippagePct}% · 数据 ${run.dataId.take(12)}")
                    if(i>0&&newest.comparable(run))Text("同一数据及初始资金：最新结果差 "+fmt(newest.result.mark-run.result.mark))
                    else if(i>0)Text("数据或初始资金不同，不作直接策略优劣比较。",style=MaterialTheme.typography.labelSmall)
                }
            }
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
                Text("最近20笔模拟成交；不含真实盘口、停牌、数量步进、税费或账户权限。")
            }
        }
    }
}
@Composable
private fun PaperInput(label:String,value:String,onChange:(String)->Unit){
    OutlinedTextField(value=value,onValueChange={onChange(it.take(24))},label={Text(label)},singleLine=true,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
}
