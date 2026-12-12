package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun BybitLocalResearchPanel(report:BybitResearchSnapshot?,busy:Boolean,onImport:()->Unit,onClear:()->Unit,fromHost:Boolean=false,syncFailed:Boolean=false){
    var expanded by remember{mutableStateOf(false)}
    val fmt=remember{DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())}
    fun pct(v:Double)=String.format(Locale.ROOT,"%+.4f%%",v/100)
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            OrbitSectionHeader("Bybit 历史成果",expanded,{expanded=!expanded},subtitle=report?.let{(if(!fromHost)"本地文件 · " else if(syncFailed)"同步失败 · 上次回执 " else "认证主机 · ")+it.saved+"/51"}?:"待导入 · 非实时")
            if(expanded){
                if(fromHost)Text("私人会话同步 · 历史模拟，不含账户和实时行情。",style=MaterialTheme.typography.bodySmall)
                else Text("仅结构校验，来源未经主机认证；不是实时行情、账户状态或交易信号。",style=MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled=!busy,onClick=onImport,modifier=Modifier.fillMaxWidth()){Text("导入 Bybit 成果 JSON")}
                if(report!=null){
                    Text((if(fromHost)"主机观测时间：" else "文件报告时间：")+fmt.format(Instant.ofEpochSecond(report.observed)))
                    Text("行情截止："+fmt.format(Instant.ofEpochMilli(report.cutoffMs)))
                    Text("采集 "+report.campaign+" · 研究 "+report.training)
                    Text("数据集 "+report.saved+"/51 · 尝试 "+report.attempted+" · 跳过 "+report.skipped)
                    Text("预留请求 "+report.reserved+"/142（非实际请求次数）")
                    Text("测试折 "+report.groups.sumOf{it.folds}+" · 观测 "+report.groups.sumOf{it.observations}+" · 新增独立窗口 0")
                    for(g in report.groups){
                        HorizontalDivider()
                        Text(if(g.market=="spot")"现货" else "线性合约",style=MaterialTheme.typography.titleSmall)
                        Text("品种 "+g.assets+" · 评估观测 "+g.observations)
                        for(s in g.scenarios){
                            Text(s.name+"：模型 "+pct(s.modelBp)+" / 每小时做多对照 "+pct(s.longBp)+" / 现金 0%")
                            Text("假设单边费/滑点 "+s.fee+"/"+s.slip+" bp · 正收益品种 "+s.positive+"/"+g.assets,style=MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text("按品种等权的每观测收益，不是累计收益；未计资金费或实际成交费用。",style=MaterialTheme.typography.bodySmall)
                    if(!fromHost)TextButton(enabled=!busy,onClick=onClear){Text("清除本地 Bybit 报告")}
                }
            }
        }
    }
}

@Composable
internal fun BybitForwardPanel(value:BybitForward?,failed:Boolean) {
    if(value==null){
        if(failed)Text("半月研究回执暂不可用",style=MaterialTheme.typography.bodySmall)
        return
    }
    var open by remember { mutableStateOf(false) }
    val label=when{
        failed -> "上次回执"
        value.state=="REVIEW" -> "待核查"
        value.state=="COMPLETE" -> "已完成"
        else -> "等待检查点"
    }
    val fmt=remember{DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
            OrbitSectionHeader("Bybit 半月研究",open,{open=!open},
                subtitle="$label · ${value.results.size/2}/3 窗口 · 预留 ${value.reserved}/54")
            if(open){
                Text("主机回执 "+fmt.format(Instant.ofEpochSecond(value.observed)),style=MaterialTheme.typography.bodySmall)
                if(value.results.isEmpty())Text("尚无完整窗口，暂无模型对照。")
                for(row in value.results){
                    val market=if(row.market=="spot")"现货" else "永续"
                    Text("第 ${row.day} 天 · $market · ${row.observations} 个观测",style=MaterialTheme.typography.labelMedium)
                    Text(String.format(Locale.ROOT,"基准 %+.3f bp   岭回归 %+.3f bp",row.baseline,row.ridge),
                        style=MaterialTheme.typography.bodyMedium)
                }
                Text("按品种等权的每观测模拟净值变化，使用中档假设成本。未计真实费率与资金费，仅供研究。",
                    style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
