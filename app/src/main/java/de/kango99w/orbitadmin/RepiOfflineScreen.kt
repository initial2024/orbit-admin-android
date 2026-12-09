package de.kango99w.orbitadmin

import android.annotation.SuppressLint
import android.net.Uri
import android.net.http.SslError
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream

/** Separate bundled renderer. No mail WebView, bridge, credentials or remote content. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun RepiOfflineScreen(mode:OrbitAppearanceMode,notice:String,onExit:()->Unit,
    onImport:()->Unit,onView:(WebView?)->Unit) {
    val context=LocalContext.current
    val importAction by rememberUpdatedState(onImport)
    val view=remember {
        WebView(context).apply {
            settings.javaScriptEnabled=true
            settings.domStorageEnabled=true // appearance only; reports remain in JS memory
            settings.allowFileAccess=false
            settings.allowContentAccess=false
            settings.javaScriptCanOpenWindowsAutomatically=false
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.cacheMode=WebSettings.LOAD_NO_CACHE
            settings.setGeolocationEnabled(false)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this,false)
            webViewClient=object:WebViewClient(){
                private fun denied()=WebResourceResponse("text/plain","UTF-8",403,"Forbidden",
                    mapOf("Cache-Control" to "no-store"),ByteArrayInputStream(ByteArray(0)))
                override fun shouldInterceptRequest(v:WebView,request:WebResourceRequest):WebResourceResponse {
                    val name=RepiOfflinePolicy.asset(request.url.toString(),request.method)?:return denied()
                    val mime=when {
                        name.endsWith(".html")->"text/html"
                        name.endsWith(".css")->"text/css"
                        else->"text/javascript"
                    }
                    return try {
                        WebResourceResponse(mime,"UTF-8",200,"OK",mapOf(
                            "Cache-Control" to "no-store",
                            "X-Content-Type-Options" to "nosniff",
                            "Content-Security-Policy" to "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'none'; img-src 'self' data:; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
                        ),context.assets.open("repi/$name"))
                    }catch(_:Exception){denied()}
                }
                override fun shouldOverrideUrlLoading(v:WebView,request:WebResourceRequest)=true
                override fun onReceivedSslError(v:WebView,handler:SslErrorHandler,error:SslError){handler.cancel()}
                override fun onPageFinished(v:WebView,url:String){
                    if(url!=RepiOfflinePolicy.ENTRY)return
                    val appearance=when(mode){OrbitAppearanceMode.SYSTEM->"system";OrbitAppearanceMode.DAY->"light";OrbitAppearanceMode.NIGHT->"dark";OrbitAppearanceMode.SOFT->"soft"}
                    v.evaluateJavascript("(()=>{const s=document.getElementById('appearance-mode');if(s){s.value='$appearance';s.dispatchEvent(new Event('change'))}})()",null)
                }
            }
            webChromeClient=object:WebChromeClient(){
                override fun onPermissionRequest(request:PermissionRequest){request.deny()}
                override fun onGeolocationPermissionsShowPrompt(origin:String?,callback:GeolocationPermissions.Callback?){callback?.invoke(origin,false,false)}
                override fun onShowFileChooser(webView:WebView,callback:ValueCallback<Array<Uri>>,params:FileChooserParams):Boolean{
                    callback.onReceiveValue(null)
                    if(webView.url==RepiOfflinePolicy.ENTRY)importAction()
                    return true
                }
            }
            setDownloadListener { _,_,_,_,_-> }
            loadUrl(RepiOfflinePolicy.ENTRY)
        }
    }
    DisposableEffect(view){
        onView(view)
        onDispose{
            onView(null)
            view.stopLoading()
            view.webChromeClient=null
            view.removeAllViews()
            view.destroy()
        }
    }
    BackHandler { onExit() }
    Column(Modifier.fillMaxSize().statusBarsPadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick=onExit){Text("返回")}
            Text("REPI 研究",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            TextButton(onClick=onImport){Text("导入")}
        }
        if(notice.isNotEmpty())Text(notice,Modifier.padding(horizontal=12.dp),style=MaterialTheme.typography.labelSmall)
        AndroidView(factory={view},modifier=Modifier.weight(1f).fillMaxWidth())
    }
}
