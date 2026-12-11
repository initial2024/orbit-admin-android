package de.kango99w.orbitadmin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.time.Instant
import java.time.Duration
import java.util.Locale
import kotlin.math.max

internal data class RepiCandle(val end: Instant, val open: Double, val high: Double,
    val low: Double, val close: Double, val volume: Double,val availableAt:Instant?=null)
internal data class RepiRow(val symbol:String,val sector:String,val score:String,
    val veto:List<String>,val features:List<Pair<String,String>>,val candles:List<RepiCandle>,
    val instrument:String,val technical:List<Pair<String,String>>,val factors:List<Pair<String,String>>,
    val quote:List<Pair<String,String>> = emptyList(),val tape:List<RepiCandle> = emptyList()){
    val paperBars get()=tape.ifEmpty{candles}
}
internal data class RepiSecFiling(val form:String,val accepted:String,val period:String,val url:String)
internal data class RepiReport(val mode:String,val source:String,val asOf:String,
    val status:String,val regime:String,val score:String,val coverage:String,
    val rows:List<RepiRow>,val pool:List<String>,val sectors:List<Pair<String,String>>,
    val diagnostics:List<String>,val changes:List<String>,val correlations:List<String>,val filings:List<RepiSecFiling> = emptyList(),val correlationPairs:List<RepiCorrelation> = emptyList(),val cpuResult:RepiCpuResult?=null)

/** Parse bounded, execution-disabled reports only; no WebView, storage or network. */
internal object RepiNativeParser {
    private fun JSONObject.str(k:String,limit:Int=240):String =
        if(isNull(k)) "" else optString(k,"").take(limit)
    private fun JSONObject.num(k:String):Double? =
        if(isNull(k)) null else optDouble(k,Double.NaN).takeIf { it.isFinite() }
    private fun number(v:Double?):String = v?.let { String.format(Locale.ROOT,"%.2f",it) } ?: "—"
    private fun JSONObject.pairs():List<Pair<String,String>> =
        keys().asSequence().take(40).map { it.take(80) to number(num(it)) }.toList()
    private fun time(value:String):Instant? = runCatching { Instant.parse(value) }.getOrNull()
    private fun candles(row:JSONObject,cutoff:Instant?):List<RepiCandle> {
        val a=row.optJSONObject("chart")?.optJSONArray("candles") ?: return emptyList()
        if(cutoff==null||a.length() !in 2..40)return emptyList()
        val result=mutableListOf<RepiCandle>()
        for(i in 0 until a.length()){
            val v=a.optJSONObject(i)?:return emptyList()
            val t=time(v.str("end"))?:return emptyList()
            val o=v.num("open")?:return emptyList()
            val h=v.num("high")?:return emptyList()
            val l=v.num("low")?:return emptyList()
            val c=v.num("close")?:return emptyList()
            val vol=v.num("volume")?:return emptyList()
            if(l<=0||h<max(o,c)||l>minOf(o,c)||vol<0||t>cutoff||
                result.lastOrNull()?.let { t<=it.end }==true)return emptyList()
            result.add(RepiCandle(t,o,h,l,c,vol))
        }
        val intervals=result.zipWithNext{a,b->Duration.between(a.end,b.end).seconds}.distinct()
        if(intervals.size!=1||intervals.single()<=0)return emptyList()
        return result
    }
    fun parse(text:String):RepiReport {
        require(text.length<=384*1024)
        val root=JSONObject(text)
        if(root.optString("schema")=="repi.cpu.result-summary.v1")return RepiCpuResultParser.parse(root)
        if(root.optString("mode")=="HISTORICAL"&&root.has("bars")&&!root.has("market"))return RepiHistoricalTape.standalone(root)
        val nested=root.optJSONObject("market")
        val m=if(nested?.optJSONObject("market")!=null)nested else root
        require(root.str("execution").ifBlank { m.str("execution") }=="DISABLED")
        // Older envelopes may omit an inner flag; an explicit contradictory flag is never accepted.
        require(listOfNotNull(root,nested,m.optJSONObject("market"),root.optJSONObject("dataset"),root.optJSONObject("sec")).all{!it.has("execution")||it.str("execution")=="DISABLED"})
        val secOnly=nested?.str("collection_status")=="NOT_REQUESTED"&&root.optJSONObject("sec")!=null&&m===root
        val mode=if(secOnly)"SEC_ONLY" else m.str("mode")
        require(mode in setOf("SYNTHETIC","HISTORICAL","PUBLIC_SNAPSHOT","SEC_ONLY"))
        val k=if(secOnly)JSONObject() else requireNotNull(m.optJSONObject("market"))
        val asOf=m.str("as_of").ifBlank { nested?.str("as_of").orEmpty() }
        val tape=root.optJSONObject("dataset")?.takeIf{!secOnly&&mode in listOf("PUBLIC_SNAPSHOT","HISTORICAL")}?.let{RepiHistoricalTape.parse(it,mode,m.str("source"),time(asOf))}
        val a=m.optJSONArray("ranked")
        val pool=m.optJSONArray("observation_pool")
        require(secOnly||(a!=null&&pool!=null))
        require((a?.length()?:0)<=100&&(pool?.length()?:0)<=100)
        val symbols=mutableSetOf<String>()
        val rows=(0 until (a?.length()?:0)).map { i->
            val row=requireNotNull(a?.optJSONObject(i))
            val s=row.str("symbol",81)
            require(s.isNotBlank()&&s.length<=80&&symbols.add(s))
            val v=requireNotNull(row.optJSONArray("veto"))
            require(v.length()<=64)
            val veto=(0 until v.length()).map { j->(v.get(j) as String).take(240) }
            val f=row.optJSONObject("features")
            val ins=row.optJSONObject("instrument")
            val tech=row.optJSONObject("technical")
            val technical=tech?.pairs().orEmpty()+tech?.optJSONObject("bollinger20")?.pairs().orEmpty()
            val obs=row.optJSONObject("risk_observation")
            val tokenSource=m.str("source").startsWith("Bybit V5 public spot API")
            val observedAt=obs?.str("observed_at")?.let(::time)
            val availableAt=obs?.str("available_at")?.let(::time)
            val reportAt=time(asOf)
            val quote=if(tokenSource&&mode=="PUBLIC_SNAPSHOT"&&obs!=null&&obs.str("symbol")==s&&
                obs.str("quote_timestamp_quality")=="RESPONSE_TIME_ONLY"&&observedAt!=null&&
                availableAt!=null&&reportAt!=null&&observedAt<=availableAt&&availableAt<=reportAt){
                val bid=obs.num("bid");val ask=obs.num("ask");val last=obs.num("last")
                if(bid!=null&&ask!=null&&last!=null&&bid>0&&ask>=bid&&last>0)listOf("公共买一 USDT" to number(bid),"公共卖一 USDT" to number(ask),"最近成交 USDT" to number(last),"转换系数" to (obs.num("xstock_multiplier")?.takeIf{it>0}?.toString()?:"—"),"接口响应时间（非成交时间）" to obs.str("observed_at")) else emptyList()
            }else emptyList()
            RepiRow(s,row.str("sector").ifBlank{"未分类"},number(row.num("score")),veto,
                listOf("5周期收益 %" to number(f?.num("return_5bar_pct")),
                    "ATR %" to number(f?.num("atr14_pct")),"相对量" to number(f?.num("relative_volume")),
                    "EMA7" to number(f?.num("ema7")),"EMA14" to number(f?.num("ema14")),"EMA28" to number(f?.num("ema28"))),
                candles(row,time(asOf)),
                listOfNotNull(ins?.str("product"),ins?.str("currency"),ins?.str("last_completed_end")).filter { it.isNotBlank() }.joinToString(" · "),
                technical,row.optJSONObject("factors")?.pairs().orEmpty(),quote,tape?.get(s).orEmpty())
        }
        val observed=(0 until (pool?.length()?:0)).map { i->
            (pool?.get(i) as String).also { require(it in symbols) }
        }
        val sec=root.optJSONObject("sec")
        val diagnostic=mutableListOf("SEC："+(sec?.str("status")?.ifBlank{"未知"}?:"未请求"))
        if(tape!=null)diagnostic.add("一次采集原始序列：${tape.values.sumOf{it.size}} 根；仅回溯收盘时点模拟，非认证历史发布时间。")
        val errors=m.optJSONObject("collection_errors")
        errors?.keys()?.asSequence()?.take(40)?.forEach { diagnostic.add(it.take(80)+"："+errors.str(it)) }
        val filings=sec?.optJSONArray("filings")
        val secCutoff=time(sec?.str("as_of").orEmpty()) ?: time(asOf)
        val secRows=mutableListOf<RepiSecFiling>()
        if(sec!=null){
            diagnostic.add("SEC仅申报元数据，不代表文件内容已审计或事件风险解除。")
            if(sec.str("error").isNotBlank())diagnostic.add(sec.str("error"))
        }
        for(i in 0 until minOf(filings?.length()?:0,30))filings?.optJSONObject(i)?.let {
            val accepted=time(it.str("accepted_at"))
            val form=it.str("form")
            val url=it.str("url",2049)
            val accession=it.str("accession")
            if(accepted!=null&&secCutoff!=null&&accepted<=secCutoff&&
                form in setOf("10-Q","10-Q/A","NT 10-Q","10-K","10-K/A","NT 10-K","8-K","8-K/A","4","4/A")&&
                accession.matches(Regex("""\d{10}-\d{2}-\d{6}"""))&&
                url.matches(Regex("""https://www\.sec\.gov/Archives/edgar/data/1045810/\d{18}/[A-Za-z0-9_.-]+"""))&&
                url.contains("/"+accession.replace("-","")+"/")&&url.substringAfterLast('/') !in listOf(".","..")){
                secRows.add(RepiSecFiling(form,accepted.toString(),it.str("report_period"),url))
            }
        }
        val changes=root.optJSONArray("changes")
        val changed=(0 until minOf(changes?.length()?:0,100)).mapNotNull { i->
            changes?.optJSONObject(i)?.let { it.str("symbol")+" · 评分变化 "+number(it.num("score_delta")?:it.num("score_change")) }
        }
        val c=m.optJSONArray("correlations")
        val correlationPairs=(0 until minOf(c?.length()?:0,276)).mapNotNull { i->
            val p=c?.optJSONObject(i)?:return@mapNotNull null
            val x=p.str("a");val y=p.str("b");val n=p.num("matched_returns");val v=p.num("pearson")
            if(x !in symbols||y !in symbols||x==y||n==null||n !in 20.0..250.0||n%1!=0.0||v==null||v !in -1.0..1.0||p.str("status")!="DESCRIPTIVE_ONLY")null
            else RepiCorrelation(x,y,v,n.toInt())
        }
        val correlations=RepiCorrelationMath.unique(correlationPairs).values.map{"${it.a} / ${it.b}: ${number(it.value)} (n=${it.samples})"}
        return RepiReport(mode,m.str("source").ifBlank{"本地报告"},asOf,
            (if(secOnly)nested?.str("collection_status") else m.str("collection_status")).orEmpty().ifBlank{"未知"},
            k.str("regime").ifBlank{"UNKNOWN"},number(k.num("score")),number(k.num("coverage_pct")),
            rows,observed,k.optJSONObject("sector_return_5bar_pct")?.pairs().orEmpty(),diagnostic,changed,correlations,secRows,correlationPairs)
    }
}

@Composable
internal fun RepiChart(candles:List<RepiCandle>){
    if(candles.isEmpty()){Text("无可验证的已收盘 K 线",style=MaterialTheme.typography.bodySmall);return}
    val grid=MaterialTheme.colorScheme.outlineVariant
    val up=Color(0xFF16845B);val down=Color(0xFFD34A53)
    Canvas(Modifier.fillMaxWidth().height(190.dp)){
        val low=candles.minOf{it.low}
        val high=candles.maxOf{it.high}
        val span=max(high-low,high*0.001)
        val top=size.height*0.05f;val bottom=size.height*0.72f
        fun y(price:Double)=bottom-((price-low)/span).toFloat()*(bottom-top)
        for(i in 0..4){val yy=top+(bottom-top)*i/4;drawLine(grid,Offset(0f,yy),Offset(size.width,yy))}
        val cell=size.width/candles.size;val w=cell*0.55f
        val vmax=max(1.0,candles.maxOf{it.volume})
        candles.forEachIndexed { i,b->
            val x=(i+0.5f)*cell;val col=if(b.close>=b.open)up else down
            drawLine(col,Offset(x,y(b.high)),Offset(x,y(b.low)),strokeWidth=1.5f)
            drawRect(col,Offset(x-w/2,minOf(y(b.open),y(b.close))),Size(w,max(1f,kotlin.math.abs(y(b.open)-y(b.close)))))
            val vh=(b.volume/vmax).toFloat()*size.height*0.20f
            drawRect(col.copy(alpha=0.65f),Offset(x-w/2,size.height-vh),Size(w,vh))
        }
    }
    val prior=candles.dropLast(1).takeLast(20)
    Text("前期低点 ${prior.minOf{it.low}} · 最新收盘 ${candles.last().close} · 前期高点 ${prior.maxOf{it.high}}",
        style=MaterialTheme.typography.bodySmall)
    val seconds=Duration.between(candles[0].end,candles[1].end).seconds
    Text("K线周期："+if(seconds%60L==0L)"${seconds/60} 分钟" else "$seconds 秒",style=MaterialTheme.typography.labelSmall)
    Text("最后收盘 UTC：${candles.last().end}",style=MaterialTheme.typography.labelSmall)
    Text("已收盘 K 线及成交量 · 不是实时价格或预测",style=MaterialTheme.typography.labelSmall)
}

@Composable
private fun RepiBlock(title:String, body:@Composable ColumnScope.()->Unit){
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
            Text(title,style=MaterialTheme.typography.titleMedium)
            body()
        }
    }
}

/** Native Compose research screen. All report content lives in the unlocked activity's memory. */
@Composable
internal fun RepiNativeScreen(mode:OrbitAppearanceMode,notice:String,reports:List<RepiReport>,
    onExit:()->Unit,onImport:()->Unit,onClear:()->Unit,onTheme:(OrbitAppearanceMode)->Unit,onPrivate:()->Unit,paperRuns:List<RepiPaperRun>,onPaperRecord:(RepiPaperRun)->Unit,onPaperExport:(String)->Unit,onPaperClear:()->Unit,paperControl:RepiPaperControl,onPaperReview:(RepiPaperRun)->Unit,onPaperPromote:()->Unit,onPaperRollback:(Int)->Unit,paperCheckpoints:List<RepiPaperCheckpoint>,onPaperImportCheckpoint:()->Unit,onPaperRestoreCheckpoint:(RepiPaperCheckpoint)->Unit,onPaperDismissCheckpoint:()->Unit){
    var reportIndex by remember(reports){mutableStateOf(0)}
    val report=reports.getOrNull(reportIndex)
    var selected by remember(report){mutableStateOf(report?.rows?.firstOrNull()?.symbol)}
    var filter by remember(report){mutableStateOf("全部")}
    var tab by remember(report){mutableStateOf(if(report?.mode=="SEC_ONLY"||report?.mode=="CPU_ONLY")"诊断" else "概览")}
    val uriHandler=LocalUriHandler.current
    var selectedFiling by remember{mutableStateOf<RepiSecFiling?>(null)}
    var secOpenError by remember{mutableStateOf(false)}
    var lab by remember{mutableStateOf(false)}
    var labTab by remember{mutableStateOf("成本凭据")}
    var replay by remember(report){mutableStateOf(false)}
    if(replay&&report!=null){
        RepiReplayScreen(report){replay=false}
        return
    }
    fun back(){if(selectedFiling!=null)selectedFiling=null else if(lab)lab=false else onExit()}
    BackHandler{back()}
    selectedFiling?.let{filing->AlertDialog(onDismissRequest={selectedFiling=null},title={Text("打开 SEC 官方原文？")},text={Text(filing.url)},confirmButton={TextButton(onClick={selectedFiling=null;secOpenError=runCatching{uriHandler.openUri(filing.url)}.isFailure}){Text("在浏览器打开")}},dismissButton={TextButton(onClick={selectedFiling=null}){Text("取消")}})}
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),horizontalArrangement=Arrangement.SpaceBetween){
            TextButton(onClick={back()}){Text(if(lab)"返回报告" else "返回")}
            Text("REPI 研究",Modifier.padding(top=12.dp),style=MaterialTheme.typography.titleMedium)
            TextButton(onClick=onImport){Text("导入报告")}
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            for(m in OrbitAppearanceMode.values())FilterChip(selected=mode==m,onClick={onTheme(m)},label={
                Text(when(m){OrbitAppearanceMode.SYSTEM->"系统";OrbitAppearanceMode.DAY->"浅色";OrbitAppearanceMode.NIGHT->"深色";OrbitAppearanceMode.SOFT->"护眼"})})
        }
        OutlinedButton(onClick=onPrivate,modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp)){Text("私人行情 · 一键研究")}
        Text(notice.ifBlank{"本地研究 · 交易执行关闭"},Modifier.padding(horizontal=14.dp),style=MaterialTheme.typography.labelSmall)
        TextButton(onClick={lab=!lab},modifier=Modifier.fillMaxWidth()){Text(if(lab)"返回报告" else "风险情景实验室")}
        if(lab){
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                for(t in listOf("成本凭据","成交复核","盈亏","分批退出","估值","模拟策略"))FilterChip(selected=labTab==t,onClick={labTab=t},label={Text(t)})
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(12.dp)){
                item{when(labTab){"成本凭据"->RepiCostEvidenceLab();"成交复核"->RepiClosedFillLab();"估值"->RepiValuationLab();"分批退出"->RepiExitLab();"模拟策略"->RepiPaperLab(report,paperRuns,onPaperRecord,onPaperExport,onPaperClear,paperControl,onPaperReview,onPaperPromote,onPaperRollback,paperCheckpoints,onPaperImportCheckpoint,onPaperRestoreCheckpoint,onPaperDismissCheckpoint);else->RepiRiskLab()}}
            }
        }else if(report==null){
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("暂无研究报告",style=MaterialTheme.typography.headlineSmall)
                Text("导入 REPI JSON 后自动解析行情、观察池、风险和图表。也可通过私人行情入口进行按需研究。不显示伪造报价。")
                Button(onClick=onImport){Text("选择本地报告")}
            }
        }else{
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                reports.forEachIndexed{i,r->FilterChip(selected=reportIndex==i,onClick={reportIndex=i},label={Text("报告 ${i+1} · ${r.mode}")})}
                TextButton(onClick=onClear){Text("清空")}
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                for(t in if(report.mode in setOf("CPU_ONLY","SEC_ONLY"))listOf("诊断") else listOf("概览","标的","多周期","相关性","诊断"))FilterChip(selected=tab==t,onClick={tab=t},label={Text(t)})
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                item{RepiBlock("数据状态"){
                    Text("${report.mode} · ${report.status}")
                    Text(report.source);Text(report.asOf.ifBlank{"时间未知"})
                    if(report.mode=="CPU_ONLY")Text("CPU样本外结果 · 模拟研究")
                    else if(report.mode=="SEC_ONLY")Text("官方公告元数据 · 不提供市场评分")
                    else {
                        Text("研究评分 ${report.score} · 覆盖 ${report.coverage}%")
                        Text("市场阶段 ${report.regime} · 非实时交易信号")
                    }
                }}
                when(tab){
                    "概览"->{
                        item{RepiBlock("历史回放"){
                            Text("仅在主动开始时逐根揭晓，不自动开始交易训练。")
                            OutlinedButton(enabled=report.rows.any{it.candles.size>=12},onClick={replay=true}){Text("开始本地 K 线回放")}
                        }}
                        item{RepiBlock("观察池"){Text(report.pool.joinToString(" · ").ifBlank{"无候选"})}}
                        item{RepiBlock("行业表现"){if(report.sectors.isEmpty())Text("无有效数据") else report.sectors.forEach{Text("${it.first}  ${it.second}%")}}}
                        item{RepiBlock("评分变化"){Text(report.changes.joinToString("\n").ifBlank{"暂无比较记录"})}}
                        item{RepiBlock("同期收益相关性"){Text(report.correlations.take(24).joinToString("\n").ifBlank{"数据缺失"});Text("描述性相关性，不代表因果或预测。",style=MaterialTheme.typography.labelSmall)}}
                    }
                    "标的"->{
                        item{Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            for(f in listOf("全部","有风险","无已记录否决"))FilterChip(selected=filter==f,onClick={filter=f},label={Text(f)})
                        }}
                        val visible=report.rows.filter{filter=="全部"||(filter=="有风险"&&it.veto.isNotEmpty())||(filter=="无已记录否决"&&it.veto.isEmpty())}
                        items(visible,key={it.symbol}){r->
                            RepiBlock(r.symbol){
                                Text("${r.sector} · 评分 ${r.score}")
                                Text(r.veto.joinToString("；"){when(it){
                                    "STALE_BAR"->"K线已过时";"INSUFFICIENT_HISTORY"->"历史数据不足";
                                    "EVENT_UNRESOLVED_OR_UNKNOWN"->"事件风险未解除或未知";
                                    "TRADABILITY_UNKNOWN_OR_BLOCKED"->"账户可交易性未知";
                                    "PUBLIC_RESEARCH_ONLY"->"仅公共研究";"MISSING_RISK_OBSERVATION"->"缺少风险观察";
                                    "WIDE_OR_UNKNOWN_SPREAD"->"价差过大或未知";else->it
                                }}.ifBlank{"无已记录否决（非交易授权）"})
                                TextButton(onClick={selected=if(selected==r.symbol)null else r.symbol}){Text(if(selected==r.symbol)"收起" else "查看原生图表")}
                                if(selected==r.symbol){
                                    if(r.instrument.isNotBlank())Text(r.instrument)
                                    if(report.source.startsWith("Bybit V5 public spot API")){
                                        Text("xStocks / USDT · 非原股报价",style=MaterialTheme.typography.titleSmall)
                                        if(r.quote.isEmpty())Text("公共盘口不可验证，不显示替代报价。")
                                        else {
                                            val responseTime=r.quote.firstOrNull{it.first=="接口响应时间（非成交时间）"}?.second
                                            var quoteNow by remember{mutableStateOf(Instant.now())}
                                            LaunchedEffect(responseTime){while(true){quoteNow=Instant.now();kotlinx.coroutines.delay(1000)}}
                                            val age=responseTime?.let{runCatching{Duration.between(Instant.parse(it),quoteNow).seconds}.getOrNull()}
                                            val label=when{age==null||age<0->"报价时效未知或设备时钟异常";age>15->"旧报价：不得作为当前可成交价格";else->"近期接口响应，成交时间仍未验证"}
                                            Text(label+" · "+(age?.takeIf{it>=0}?.toString()?:"未知")+" 秒",color=if(age!=null&&age in 0..15)MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                                            r.quote.forEach{Text(it.first+"："+it.second,style=MaterialTheme.typography.bodySmall)}
                                        }
                                        Text("历史公共快照，非账户可成交保证。",style=MaterialTheme.typography.labelSmall)
                                    }
                                    if(r.tape.isNotEmpty())Text("模拟数据 ${r.tape.size} 根 · 图表仅显示最近40根")
                                    RepiChart(r.candles)
                                    if(r.candles.size>=2){
                                        val prior=r.candles.dropLast(1).takeLast(20)
                                        Text("条件情景（非预测）",style=MaterialTheme.typography.titleSmall)
                                        Text("向上：后续收盘高于 ${prior.maxOf{it.high}} 时复核量价；区间：继续观察；向下：跌破 ${prior.minOf{it.low}} 时重新评估。",style=MaterialTheme.typography.bodySmall)
                                    }
                                    (r.features+r.factors+r.technical).forEach{Text("${it.first}：${it.second}",style=MaterialTheme.typography.bodySmall)}
                                }
                            }
                        }
                    }
                    "多周期"->item{RepiBlock("多周期对照"){RepiComparePanel(reports,report)}}
                    "相关性"->item{RepiBlock("相关性矩阵"){RepiCorrelationPanel(report)}}
                    else->item{RepiBlock("数据与公告诊断"){
                        report.diagnostics.forEach{Text(it)}
                        report.cpuResult?.let{RepiCpuResultPanel(it)}
                        if(secOpenError)Text("无法打开浏览器",color=MaterialTheme.colorScheme.error)
                        report.filings.forEach{filing->
                            Text(filing.form+" · "+filing.accepted)
                            if(filing.period.isNotBlank())Text("报告期："+filing.period)
                            TextButton(onClick={selectedFiling=filing}){Text("查看 SEC 原文")}
                        }
                    }}
                }
            }
        }
    }
}
