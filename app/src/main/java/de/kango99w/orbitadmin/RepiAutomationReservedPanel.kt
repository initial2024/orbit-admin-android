package de.kango99w.orbitadmin

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Local-only reserved navigation surface. No execution capability or credentials.
 * A remote response cannot enable actions in this build.
 */
@Composable
internal fun RepiAutomationReservedPanel(){
    Text("自动化交易 · 预留",style=MaterialTheme.typography.titleLarge)
    ElevatedCard(modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("尚未开放",style=MaterialTheme.typography.titleMedium)
            Text("当前仅支持历史研究与模拟回测；此页面不连接交易账户，不发送订单，也不后台运行交易任务。",style=MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            Text("执行状态：禁用")
            Text("账户连接：未开放")
            Text("策略授权：未开放")
            Text("风控与停止机制：待独立验收")
            Text("运行记录：无交易服务回执")
        }
    }
    Text("后续版本可沿用此入口。正式交易功能须另行审核、明确授权并验证风控；研究成绩不能自动解锁交易。",style=MaterialTheme.typography.bodySmall)
}
