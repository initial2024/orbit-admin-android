package de.kango99w.orbitadmin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun PrivateContactSuggestions(owner:String,store:PrivateContactsStore,current:String,
 enabled:Boolean,stillAuthorized:()->Boolean,onSelect:(String)->Unit) {
    val epoch=remember(owner){store.epoch()}
    if(!stillAuthorized()||epoch!=store.epoch())return
    var contacts by remember(owner,epoch){mutableStateOf(emptyList<PrivateContact>())}
    LaunchedEffect(owner,epoch){
        val rows=withContext(Dispatchers.IO){store.load(owner,epoch)}
        if(stillAuthorized()&&epoch==store.epoch())contacts=rows.orEmpty()
    }
    val matches=remember(contacts,current){PrivateContactPolicy.suggestions(contacts,current)}
    if(enabled&&matches.isNotEmpty())Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        color=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.5f),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(8.dp)){
            Text("联系人建议",style=MaterialTheme.typography.labelMedium)
            matches.forEach{contact->
                TextButton(onClick={if(stillAuthorized()&&epoch==store.epoch())onSelect(contact.email)}){
                    Column(Modifier.fillMaxWidth()){
                        Text(contact.name.ifBlank{contact.email},style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        if(contact.name.isNotBlank())Text(contact.email,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
