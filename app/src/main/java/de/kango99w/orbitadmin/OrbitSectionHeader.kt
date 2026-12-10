package de.kango99w.orbitadmin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One compact, accessible disclosure row. Expansion is presentation-only. */
@Composable
internal fun OrbitSectionHeader(title:String,expanded:Boolean,onToggle:()->Unit,
    modifier:Modifier=Modifier,subtitle:String?=null){
    Row(modifier.fillMaxWidth().heightIn(min=48.dp)
        .clickable(role=Role.Button,onClick=onToggle)
        .semantics{stateDescription=if(expanded)"已展开" else "已收起"}
        .padding(horizontal=6.dp,vertical=5.dp),
        verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Text(title,style=MaterialTheme.typography.titleSmall)
            if(!subtitle.isNullOrBlank())Text(subtitle,maxLines=2,overflow=TextOverflow.Ellipsis,
                style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if(expanded)"收起" else "展开",style=MaterialTheme.typography.labelMedium,
            color=MaterialTheme.colorScheme.primary)
    }
}
