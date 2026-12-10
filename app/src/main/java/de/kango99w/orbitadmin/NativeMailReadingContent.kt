package de.kango99w.orbitadmin

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.text.Html
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.BackgroundColorSpan
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** Shared native reader for ordinary and administrator mail; no embedded browser. */
@Composable
fun NativeMailReadingContent(
    messageKey: String,
    plainText: String,
    htmlBody: String,
    safeLinks: List<NativeSafeMailLink>,
    possibleCode: String = ""
) {
    val context=LocalContext.current
    var formatted by remember(messageKey,htmlBody.isNotBlank()) { mutableStateOf(htmlBody.isNotBlank()) }
    var confirmLink by remember(messageKey) { mutableStateOf<NativeSafeMailLink?>(null) }
    var notice by remember(messageKey) { mutableStateOf("") }
    var readingSize by remember(messageKey) { mutableStateOf(16) }
    var readingSettingsExpanded by remember(messageKey) { mutableStateOf(false) }
    val locale=java.util.Locale.getDefault()
    fun t(zh:String,hant:String,en:String)=when {
        MailCodeCandidate.isTraditionalChinese(locale)->hant
        MailCodeCandidate.isEnglish(locale)->en
        else->zh
    }
    val color=MaterialTheme.colorScheme.onSurface.toArgb()
    val html=htmlBody.take(16000)
    val text=plainText.take(16000).replace("\r\n","\n").replace("\r","\n")
    val truncated=if(formatted && html.isNotBlank()) htmlBody.length>16000 else plainText.length>16000
    val priorityLink=remember(messageKey,safeLinks){NativeMailLinks.priority(safeLinks)}
    var allLinksExpanded by remember(messageKey){mutableStateOf(false)}
    // Reuse parsed Spanned formatting across checkbox, notice and link-dialog
    // recompositions; reparsing a large MIME body on every click caused jank.
    val styledBody=remember(messageKey,html,text) {
        try { SpannableString(Html.fromHtml(html,Html.FROM_HTML_MODE_COMPACT)).apply {
            getSpans(0,length,ForegroundColorSpan::class.java).forEach{removeSpan(it)}
            getSpans(0,length,BackgroundColorSpan::class.java).forEach{removeSpan(it)}
        } }
        catch (_: Exception) { text }
    }

    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        // When no OTP is detected, put the best extracted action where users
        // expect the code card. Never auto-open or treat the URL as verified.
        priorityLink?.let { link ->
            Card(
                modifier=Modifier.fillMaxWidth(),
                colors=CardDefaults.cardColors(
                    containerColor=MaterialTheme.colorScheme.primaryContainer.copy(alpha=0.72f))
            ) {
                Column(modifier=Modifier.padding(14.dp),
                    verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    Text(t("候选验证链接","候選驗證連結","Candidate verification link"),
                        style=MaterialTheme.typography.titleMedium,
                        color=MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(link.label,style=MaterialTheme.typography.bodyMedium)
                    Text(t("目标域名：","目標網域：","Destination: ")+link.host,
                        style=MaterialTheme.typography.labelMedium)
                    Text(t("此链接仅来自邮件内容，请核对域名。","此連結僅來自郵件內容，請核對網域。","This link is from the email. Check its destination."),
                        style=MaterialTheme.typography.bodySmall)
                    Row(modifier=Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick={
                            notice = if (SensitiveMailClipboard.copy(context, ClipData.newPlainText("邮件链接", link.url))) t("链接已复制；90 秒后尝试自动清理。","連結已複製；90 秒後嘗試自動清除。","Link copied; automatic clearing is attempted after 90 seconds.") else t("复制失败，请重试。","複製失敗，請重試。","Copy failed. Try again.")
                        }) { Text(t("复制链接","複製連結","Copy link")) }
                        Button(onClick={confirmLink=link}) { Text(t("查看链接","查看連結","Review link")) }
                    }
                }
            }
        }
        Row(modifier=Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Text(t("邮件正文","郵件正文","Message"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
            TextButton(onClick={readingSettingsExpanded=!readingSettingsExpanded}){
                Text(if(readingSettingsExpanded)t("收起设置","收起設定","Hide settings") else t("阅读设置","閱讀設定","Reading settings"))
            }
        }
        if(readingSettingsExpanded){
        Row(modifier=Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if(html.isNotBlank()) {
                OutlinedButton(onClick={formatted=true}) {
                    Text(if(formatted)t("✓ 排版正文","✓ 排版正文","✓ Formatted") else t("排版正文","排版正文","Formatted"))
                }
                if(text.isNotBlank()) OutlinedButton(onClick={formatted=false}) {
                    Text(if(!formatted)t("✓ 纯文本","✓ 純文字","✓ Plain text") else t("纯文本","純文字","Plain text"))
                }
            } else Text(t("纯文本正文","純文字正文","Plain text body"),style=MaterialTheme.typography.labelMedium)
        }
        Row(modifier=Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled=readingSize>14,onClick={readingSize=(readingSize-2).coerceAtLeast(14)}) { Text(t("字号 −","字級 −","A −")) }
            TextButton(onClick={readingSize=16}) { Text("${readingSize}sp") }
            OutlinedButton(enabled=readingSize<22,onClick={readingSize=(readingSize+2).coerceAtMost(22)}) { Text(t("字号 ＋","字級 ＋","A +")) }
        }
        }
        Surface(modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.35f)) {
          Column(modifier=Modifier.padding(14.dp)) {
          if(formatted && html.isNotBlank()) {
            AndroidView(modifier=Modifier.fillMaxWidth(),
                factory={ctx -> TextView(ctx).apply {
                    textSize=16f
                    setLineSpacing(0f,1.35f)
                    setTextIsSelectable(true)
                    autoLinkMask=0
                    linksClickable=false
                    movementMethod=null
                }},
                update={view ->
                    view.setTextColor(color)
                    view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,readingSize.toFloat())
                    // Sanitized first-party HTML: native spans only, never a WebView.
                    if(view.tag !== styledBody) {
                        view.text=styledBody
                        view.tag=styledBody
                    }
                }
            )
        } else SelectionContainer {
            Text(text.ifBlank { t("此邮件没有可读取的文字正文。","此郵件沒有可讀取的文字正文。","No readable text in this email.") },
                style=MaterialTheme.typography.bodyLarge.copy(fontSize=readingSize.sp,lineHeight=(readingSize*1.55f).sp))
          }
          }
        }
        if(truncated) Text(t("正文超过本机预览上限，当前仅显示前 16000 个字符。","正文超過本機預覽上限，目前僅顯示前 16000 個字元。","Preview limited to the first 16,000 characters."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(t("仅在本机排版；远程图片与脚本不会自动加载。","僅在本機排版；遠端圖片與指令碼不會自動載入。","Rendered on device; remote images and scripts do not load automatically."),
            style=MaterialTheme.typography.labelSmall)
        HorizontalDivider()
        Text(t("提取的链接 · ","擷取的連結 · ","Extracted links · ")+safeLinks.size,style=MaterialTheme.typography.titleMedium)
        if(safeLinks.isEmpty()) {
            Text(t("未找到有效 HTTPS 链接。附件、二维码及未升级服务端的隐藏超链接可能无法识别。","找不到有效 HTTPS 連結。附件、QR 碼及未升級伺服器的隱藏超連結可能無法辨識。","No HTTPS links found. Attachments, QR codes or hidden links may not be detected."),
                style=MaterialTheme.typography.bodySmall)
        } else {
            TextButton(onClick={allLinksExpanded=!allLinksExpanded}){Text(if(allLinksExpanded)t("收起全部链接","收起全部連結","Hide links") else t("展开全部链接","展開全部連結","Show all links"))}
            if(allLinksExpanded)safeLinks.take(12).forEach { link ->
            Column(modifier=Modifier.fillMaxWidth().padding(vertical=4.dp),
                verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(link.label,style=MaterialTheme.typography.titleSmall)
                Text(t("目标域名：","目標網域：","Destination: ")+link.host,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier=Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick={
                        notice = if (SensitiveMailClipboard.copy(context, ClipData.newPlainText("邮件链接", link.url))) t("链接已复制；90 秒后尝试自动清理。","連結已複製；90 秒後嘗試自動清除。","Link copied; automatic clearing is attempted after 90 seconds.") else t("复制失败，请重试。","複製失敗，請重試。","Copy failed. Try again.")
                    }) { Text(t("复制链接","複製連結","Copy link")) }
                    OutlinedButton(onClick={confirmLink=link}) { Text(t("查看链接","查看連結","Review link")) }
                }
                HorizontalDivider()
            }
        }
        }
        if(notice.isNotBlank()) Text(notice,style=MaterialTheme.typography.bodySmall)
    }
    confirmLink?.let { target ->
        AlertDialog(
            onDismissRequest={confirmLink=null},
            title={Text(t("确认打开外部链接？","確認開啟外部連結？","Open external link?"))},
            text={Column(Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(t("链接来自邮件，不代表发送方可信。请先核对域名：","連結來自郵件，不代表寄件者可信。請先核對網域：","A link in an email does not establish sender trust. Check the destination:"))
                Text(target.host,style=MaterialTheme.typography.titleMedium)
                SelectionContainer { Text(target.url,style=MaterialTheme.typography.bodySmall) }
                Text(t("确认后才会交给外部浏览器，不在 APK 内自动登录。","確認後才會交給外部瀏覽器，不在應用程式內自動登入。","Confirmation opens the external browser; the app does not sign in automatically."),
                    style=MaterialTheme.typography.bodySmall)
            }},
            confirmButton={TextButton(onClick={
                confirmLink=null
                val safe=NativeMailLinks.approved(target.url)
                if(safe==null) notice=t("链接已被安全校验拒绝。","連結已被安全檢查拒絕。","Link rejected by safety checks.")
                else try {
                    val intent=Intent(Intent.ACTION_VIEW,Uri.parse(safe.url))
                        .addCategory(Intent.CATEGORY_BROWSABLE)
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    notice=t("设备没有可用的外部浏览器。","裝置沒有可用的外部瀏覽器。","No external browser available.")
                } catch (_: SecurityException) {
                    notice=t("浏览器调用受到系统限制。","瀏覽器呼叫受到系統限制。","The system blocked opening the browser.")
                }
            }) { Text(t("用浏览器打开","用瀏覽器開啟","Open in browser")) }},
            dismissButton={TextButton(onClick={confirmLink=null}) { Text(t("取消","取消","Cancel")) }}
        )
    }
}
