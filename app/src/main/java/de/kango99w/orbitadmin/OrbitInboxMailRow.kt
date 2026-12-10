package de.kango99w.orbitadmin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Shared native mail presentation only. Caller owns read permission and navigation.
 * null unread means the ordinary read-only API did not supply a read state. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OrbitInboxMailRow(
    sender:String, subject:String, receivedAt:String,
    unread:Boolean?, possibleCode:Boolean, historical:Boolean=false,
    enabled:Boolean=true, onOpen:()->Unit, sourceLabel:String="", manualLabel:String="", selected:Boolean=false, selectionMode:Boolean=false, onLongPress:(()->Unit)?=null, avatar:@Composable ()->Unit
) {
    val palette=MaterialTheme.colorScheme
    val traditional=MailCodeCandidate.isTraditionalChinese()
    val shape=RoundedCornerShape(12.dp)
    Surface(
        modifier=Modifier.fillMaxWidth().clip(shape)
            .combinedClickable(enabled=enabled,role=Role.Button,onClick=onOpen,onLongClick=onLongPress)
            .semantics { if(unread!=null)stateDescription=if(unread) { if(traditional)"未讀" else "未读" } else { if(traditional)"已讀" else "已读" } },
        shape=shape,
        border=BorderStroke(1.dp,if(selected)palette.primary else palette.outline.copy(alpha=0.18f)),
        color=if(selected)palette.primaryContainer else if(unread==true)palette.primaryContainer.copy(alpha=0.24f)
            else palette.surface
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min=70.dp).padding(horizontal=12.dp,vertical=9.dp),
            horizontalArrangement=Arrangement.spacedBy(9.dp),
            verticalAlignment=Alignment.CenterVertically) {
            if(selectionMode) Checkbox(checked=selected,onCheckedChange=null) else avatar()
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text(sender.ifBlank{if(traditional)"未知寄件者" else "未知发件人"},
                        modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,
                        style=if(unread==true||unread==null)MaterialTheme.typography.titleSmall
                            else MaterialTheme.typography.bodyMedium)
                    Text(receivedAt,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,color=palette.onSurfaceVariant,modifier=Modifier.widthIn(max=96.dp))
                    if(unread==true) Surface(shape=CircleShape,color=palette.primary,modifier=Modifier.size(8.dp)) {}
                }
                Text(subject.ifBlank{if(traditional)"（無主旨）" else "（无主题）"},
                    maxLines=2,overflow=TextOverflow.Ellipsis,
                    style=if(unread==true)MaterialTheme.typography.titleSmall
                        else MaterialTheme.typography.bodyMedium)
                if(sourceLabel.isNotBlank() || possibleCode || historical) Row(verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    if(sourceLabel.isNotBlank())Text(sourceLabel,modifier=Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,color=palette.primary)
                    else Spacer(Modifier.weight(1f))
                    if(possibleCode && !historical) Surface(shape=RoundedCornerShape(8.dp),
                        color=palette.secondaryContainer) {
                        Text(if(traditional)"疑似驗證" else "疑似验证",
                            Modifier.padding(horizontal=6.dp,vertical=3.dp),
                            style=MaterialTheme.typography.labelSmall,color=palette.onSecondaryContainer)
                    }
                    if(historical)Text(if(traditional)"未核驗" else "未核验",
                        style=MaterialTheme.typography.labelSmall,color=palette.onSurfaceVariant)
                }
                if(manualLabel.isNotBlank())Text(manualLabel,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,color=palette.onSurfaceVariant)
            }
        }
    }
}
