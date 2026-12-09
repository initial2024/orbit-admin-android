package de.kango99w.orbitadmin

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

internal data class RepiCorrelation(val a:String,val b:String,val value:Double,val samples:Int)
internal object RepiCorrelationMath {
    fun key(a:String,b:String)=if(a<b)a to b else b to a
    // Ambiguous duplicate pairs are not treated as independent observations.
    fun unique(rows:List<RepiCorrelation>):Map<Pair<String,String>,RepiCorrelation> =
        rows.filter{it.a!=it.b&&it.value.isFinite()&&it.value in -1.0..1.0&&it.samples in 20..250}
            .groupBy{key(it.a,it.b)}.mapNotNull{(k,v)->if(v.size==1)k to v.single() else null}.toMap()
}
@Composable
internal fun RepiCorrelationPanel(report:RepiReport){
    val symbols=report.rows.map{it.symbol}.distinct()
    val pairs=remember(report){RepiCorrelationMath.unique(report.correlationPairs)}
    var page by remember(report){mutableStateOf(0)}
    var detail by remember(report){mutableStateOf<RepiCorrelation?>(null)}
    if(symbols.size<2){Text("至少需要两个标的。");return}
    val blocks=symbols.chunked(8)
    val visible=blocks.getOrElse(page){blocks.first()}
    Text("同期收益相关性 · Pearson",style=MaterialTheme.typography.titleMedium)
    Text("每个格子显示相同时间区间配对收益的相关系数。— 表示无可靠数据；对角线不计算。点击格子查看样本数。")
    if(blocks.size>1){
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
            TextButton(enabled=page>0,onClick={page--}){Text("上一组")}
            Text("${page+1}/${blocks.size}")
            TextButton(enabled=page<blocks.lastIndex,onClick={page++}){Text("下一组")}
        }
    }
    Column(Modifier.horizontalScroll(rememberScrollState())){
        Row{
            Box(Modifier.width(112.dp).height(42.dp))
            visible.forEach{s->Box(Modifier.width(82.dp).height(42.dp),contentAlignment=Alignment.Center){Text(s,style=MaterialTheme.typography.labelSmall,maxLines=2)}}
        }
        symbols.forEach{s->
            Row(verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.width(112.dp).height(42.dp)){Text(s,style=MaterialTheme.typography.labelMedium,maxLines=2)}
                visible.forEach{t->
                    val p=pairs[RepiCorrelationMath.key(s,t)]
                    val color=when{
                        p==null->MaterialTheme.colorScheme.surfaceVariant
                        p.value>=0->MaterialTheme.colorScheme.primary.copy(alpha=(0.08+0.22*p.value).toFloat())
                        else->MaterialTheme.colorScheme.error.copy(alpha=(0.08-0.22*p.value).toFloat())
                    }
                    Surface(modifier=Modifier.padding(1.dp).width(80.dp).height(40.dp),color=color,
                        onClick={detail=p},enabled=p!=null){
                        Box(contentAlignment=Alignment.Center){Text(p?.let{String.format(Locale.ROOT,"%+.2f",it.value)}?:"—",style=MaterialTheme.typography.labelMedium)}
                    }
                }
            }
        }
    }
    detail?.let{p->Text("${p.a} / ${p.b} · 配对收益样本 n=${p.samples} · r="+String.format(Locale.ROOT,"%+.4f",p.value))}
    if(pairs.isEmpty())Text("无有效配对数据，不填充零或推算缺失值。")
    Text("相关性不等于因果、独立性或未来表现；不同周期或来源不合并。",style=MaterialTheme.typography.labelSmall)
}
