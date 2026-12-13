package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun RepiCostCalculatorPanel(){
    var expanded by remember{mutableStateOf(false)}
    var short by remember{mutableStateOf(false)}
    var entry by remember{mutableStateOf("")}
    var quantity by remember{mutableStateOf("")}
    var stop by remember{mutableStateOf("")}
    var target by remember{mutableStateOf("")}
    var entryFee by remember{mutableStateOf("")}
    var exitFee by remember{mutableStateOf("")}
    var stopCost by remember{mutableStateOf("")}
    var targetCost by remember{mutableStateOf("")}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            OrbitSectionHeader("离线净盈亏计算",expanded,{expanded=!expanded},subtitle="手工输入 · 不下单")
            if(expanded){
                Text("仅现货做多或线性合约；不支持反向合约、强平价或自动仓位。所有费用统一换算为报价币。",style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    FilterChip(selected=!short,onClick={short=false},label={Text("做多")})
                    FilterChip(selected=short,onClick={short=true},label={Text("做空（线性合约）")})
                }
                RepiCostField("预估入场成交价",entry,{entry=it})
                RepiCostField("基础资产数量（非保证金）",quantity,{quantity=it})
                RepiCostField("止损预估成交价",stop,{stop=it})
                RepiCostField("止盈预估成交价",target,{target=it})
                RepiCostField("入场手续费 %",entryFee,{entryFee=it})
                RepiCostField("退出手续费 %",exitFee,{exitFee=it})
                RepiCostField("止损其他费用（含资金费，报价币）",stopCost,{stopCost=it})
                RepiCostField("止盈其他费用（含资金费，报价币）",targetCost,{targetCost=it})
                Text("其他费用：正数为成本，负数为收入；只有确认不适用才填0。滑点体现在预估成交价，不重复扣除。",style=MaterialTheme.typography.labelSmall)
                val numbers=listOf(entry,stop,target,quantity,entryFee,exitFee,stopCost,targetCost).map{it.toDoubleOrNull()}
                val r=if(numbers.all{it!=null})RepiCostMath.risk(short,numbers[0]!!,numbers[1]!!,numbers[2]!!,numbers[3]!!,numbers[4]!!,numbers[5]!!,numbers[6]!!,numbers[7]!!)else null
                fun fmt(v:Double)=String.format(Locale.US,"%.8g",v)
                if(r==null)Text("请填写全部有效参数并确认止损、止盈方向；未知费用不默认为零。",style=MaterialTheme.typography.bodySmall)
                else{
                    HorizontalDivider()
                    Text("止损情景净盈亏："+fmt(r.stop.net))
                    Text("止盈情景净盈亏："+fmt(r.target.net))
                    Text("止损 / 止盈保本价："+fmt(r.stop.breakEven)+" / "+fmt(r.target.breakEven))
                    Text("净盈亏比："+(r.rewardRisk?.let{fmt(it)+":1"}?:"不适用"))
                    Text("入场费 "+fmt(r.stop.entryFee)+" · 止损退出费 "+fmt(r.stop.exitFee)+" · 止盈退出费 "+fmt(r.target.exitFee),style=MaterialTheme.typography.labelSmall)
                    Text("止损 / 止盈毛盈亏："+fmt(r.stop.gross)+" / "+fmt(r.target.gross),style=MaterialTheme.typography.labelSmall)
                    Text("仅为手工情景估算，不是订单建议。跳空、费用变化和强平可能使实际结果不同。",style=MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick={entry="";quantity="";stop="";target="";entryFee="";exitFee="";stopCost="";targetCost=""}){Text("清空输入")}
            }
        }
    }
}
@Composable
private fun RepiCostField(label:String,value:String,onChange:(String)->Unit){
    OutlinedTextField(value=value,onValueChange={onChange(it.take(32))},label={Text(label)},singleLine=true,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Text))
}
