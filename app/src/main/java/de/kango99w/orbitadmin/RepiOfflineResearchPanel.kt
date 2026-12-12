package de.kango99w.orbitadmin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

internal data class RepiResearchOverview(val beatsEma:Int,val beatsHold:Int,val positive:Int,val worstDrawdown:Double)
internal fun offlineResearchOverview(items:List<RepiOfflineExperiment>)=RepiResearchOverview(
    items.count{it.net>it.ema},items.count{it.net>it.hold},items.count{it.net>0},items.maxOfOrNull{it.drawdown}?:0.0)
private fun pct(v:Double)=String.format(Locale.ROOT,"%+.2f%%",v)
private fun magnitude(v:Double)=String.format(Locale.ROOT,"%.2f%%",v)

@Composable
private fun ResearchMetric(label:String,value:String,modifier:Modifier=Modifier){
    Surface(modifier=modifier,shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
        Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
            Text(label,style=MaterialTheme.typography.labelSmall)
            Text(value,style=MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
internal fun ResearchReturnBar(label:String,value:Double,scale:Double,series:Color){
    val axis=MaterialTheme.colorScheme.outline
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
        Text(label,Modifier.width(60.dp),style=MaterialTheme.typography.labelSmall)
        Canvas(Modifier.weight(1f).height(13.dp)){
            val mid=size.width/2
            val width=(abs(value)/scale).coerceIn(0.0,1.0).toFloat()*mid
            drawLine(axis,Offset(mid,0f),Offset(mid,size.height),strokeWidth=1.dp.toPx())
            if(width>0f)drawRect(series,Offset(if(value>=0)mid else mid-width,2.dp.toPx()),Size(width,(size.height-4.dp.toPx()).coerceAtLeast(1f)))
        }
        Text(pct(value),Modifier.widthIn(min=72.dp),style=MaterialTheme.typography.labelMedium,color=if(value<0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun RepiOfflineResearchPanel(hostSnapshot:RepiOfflineResearchStatus?,busy:Boolean,onRefresh:()->Unit,imported:RepiOfflineResearchStatus?,onImport:()->Unit,onClear:()->Unit,checkedAt:Long?,readError:String?){
    var localSelected by remember(imported){mutableStateOf(false)}
    val local=localSelected&&imported!=null
    val snapshot=if(local)imported else hostSnapshot
    var expanded by remember{mutableStateOf(false)}
    var backupExpanded by remember{mutableStateOf(false)}
    var page by remember{mutableStateOf(0)}
    var order by remember{mutableStateOf(0)}
    var showChart by remember{mutableStateOf(false)}
    var metricsExpanded by remember{mutableStateOf(false)}
    var comparisonExpanded by remember{mutableStateOf(false)}
    val modelColor=MaterialTheme.colorScheme.primary
    val emaColor=MaterialTheme.colorScheme.tertiary
    val holdColor=MaterialTheme.colorScheme.secondary
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                Column(Modifier.weight(1f)){
                    Text("研究成果",style=MaterialTheme.typography.headlineSmall)
                    Text(snapshot?.let{"${it.completed}/${it.planned} 项 · ${it.bars} 根行情"}?:"等待主机回执",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick={expanded=!expanded}){Text(if(expanded)"收起" else "展开")}
            }
            if(expanded){
                Surface(color=MaterialTheme.colorScheme.errorContainer,shape=MaterialTheme.shapes.small){
                    Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                        Text("探索性结果 · 未通过独立验证",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.onErrorContainer)
                        Text("真实交易禁用；训练完成不等于策略有效。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Text(if(local)"本地文件" else "主机成果",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                    OutlinedButton(onClick={localSelected=false;onRefresh()},enabled=!busy){Text("刷新")}
                }
                if(!local&&readError!=null)Text(if(hostSnapshot!=null)"同步失败 · 保留上次已认证成果" else "成果暂不可用 · "+readError,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                if(!local&&checkedAt!=null)Text("上次成功拉取："+DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(checkedAt)),style=MaterialTheme.typography.labelSmall)
                TextButton(onClick={backupExpanded=!backupExpanded}){Text(if(backupExpanded)"收起离线备用工具" else "离线备用工具")}
                if(backupExpanded){
                    if(imported!=null)Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        FilterChip(selected=!local,onClick={localSelected=false;page=0},label={Text("主机成果")})
                        FilterChip(selected=local,onClick={localSelected=true;page=0},label={Text("本地文件")})
                    }
                    OutlinedButton(onClick=onImport,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("导入本地 JSON")}
                    if(imported!=null)TextButton(onClick={onClear();localSelected=false;page=0},enabled=!busy){Text("清除本地报告")}
                }
                if(local)Text("本地导入 · 仅结构校验，来源及内容未经主机认证；不代表当前主机状态。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                if(snapshot==null)Text("尚无有效回执。旧版主机可能尚未开放接口，不显示假数据。")
                else{
                    val fmt=DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
                    Text((if(local)"文件声明时间：" else "主机成果观测：")+fmt.format(Instant.ofEpochSecond(snapshot.observed)),style=MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        ResearchMetric("已完成实验","${snapshot.completed}/${snapshot.planned}",Modifier.weight(1f))
                        ResearchMetric("已验历史行情",snapshot.bars.toString()+" 根",Modifier.weight(1f))
                    }
                    OrbitSectionHeader("库存及验证详情",metricsExpanded,{metricsExpanded=!metricsExpanded})
                    if(metricsExpanded){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        ResearchMetric("待研究",snapshot.pending.toString(),Modifier.weight(1f))
                        ResearchMetric("待复核窗口",snapshot.review.toString(),Modifier.weight(1f))
                    }
                    if(snapshot.planned>0)LinearProgressIndicator(progress={snapshot.completed.toFloat()/snapshot.planned},modifier=Modifier.fillMaxWidth())
                    Text("${snapshot.windows} 个库存窗口 · ${snapshot.assetFolds} 个测试折 · ${snapshot.distinctBlocks} 个不同日期块",style=MaterialTheme.typography.bodySmall)
                    }
                    Text("进程状态未知 · 独立验证 0 · 复权与可用时刻未认证",style=MaterialTheme.typography.bodySmall)
                    if(snapshot.items.isNotEmpty()){
                        val overview=offlineResearchOverview(snapshot.items)
                        val cashBeat=snapshot.items.count{it.net>0.0}
                        HorizontalDivider()
                        Text("模型表现",style=MaterialTheme.typography.titleMedium)
                        OrbitSectionHeader("实验明细与对照图",comparisonExpanded,{comparisonExpanded=!comparisonExpanded},subtitle="超过持有 ${overview.beatsHold}/${snapshot.completed} · 最大回撤 ${magnitude(overview.worstDrawdown)}")
                        if(overview.beatsHold==0)Text("目前没有实验超过买入持有基准。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                        if(comparisonExpanded){
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            ResearchMetric("超过现金","${cashBeat}/${snapshot.completed}",Modifier.weight(1f))
                            ResearchMetric("超过 EMA","${overview.beatsEma}/${snapshot.completed}",Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            ResearchMetric("超过持有","${overview.beatsHold}/${snapshot.completed}",Modifier.weight(1f))
                            ResearchMetric("最大回撤",magnitude(overview.worstDrawdown),Modifier.weight(1f))
                        }
                        Text("按实验计数，不是独立样本胜率或组合收益。",style=MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                            listOf("原始顺序","净收益","回撤").forEachIndexed{i,label->
                                FilterChip(selected=order==i,onClick={order=i;page=0},label={Text(label,style=MaterialTheme.typography.labelSmall)})
                            }
                        }
                        val ordered=when(order){1->snapshot.items.sortedByDescending{it.net};2->snapshot.items.sortedByDescending{it.drawdown};else->snapshot.items}
                        val pages=ordered.chunked(if(showChart)1 else 4)
                        val index=page.coerceIn(0,pages.lastIndex)
                        val scale=snapshot.items.maxOf{maxOf(abs(it.net),abs(it.ema),abs(it.hold))}.coerceAtLeast(1.0)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilterChip(selected=!showChart,onClick={showChart=false;page=0},label={Text("成绩表")})
                            FilterChip(selected=showChart,onClick={showChart=true;page=0},label={Text("收益对比图")})
                        }
                        if(showChart){
                        Text("历史回测收益对比",style=MaterialTheme.typography.titleMedium)
                        Text("统一零轴与比例 · 左负右正 · 全部实验同一尺度",style=MaterialTheme.typography.labelSmall)
                        for(r in pages[index]){
                            Text(r.symbol+" · "+r.bars+" 根 · "+r.folds+" 折",style=MaterialTheme.typography.titleSmall)
                            ResearchReturnBar("研究模型",r.net,scale,modelColor)
                            ResearchReturnBar("EMA 对照",r.ema,scale,emaColor)
                            ResearchReturnBar("买入持有",r.hold,scale,holdColor)
                            ResearchReturnBar("现金基准",0.0,scale,MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("最大回撤 "+magnitude(r.drawdown)+" · 正收益折 "+r.positive+"/"+r.folds,style=MaterialTheme.typography.labelSmall)
                        }
                        }else{
                        Text("研究成绩表",style=MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth()){
                            listOf("标的","净收益","回撤","盈利折").forEach{Text(it,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall)}
                        }
                        for(r in pages[index]){
                            Row(Modifier.fillMaxWidth()){
                                Text(r.symbol,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                                Text(pct(r.net),Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                                Text(magnitude(r.drawdown),Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                                Text("${r.positive}/${r.folds}",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                            }
                            Text("实验 "+r.id.take(12),style=MaterialTheme.typography.labelSmall)
                        }
                        }
                        RepiPageControls(index,pages.size){page=it}
                        }
                    }
                }
                Text("模拟平均收益不等于实际成交收益；无自动交易能力。",style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
