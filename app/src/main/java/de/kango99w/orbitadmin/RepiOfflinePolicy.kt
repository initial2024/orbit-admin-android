package de.kango99w.orbitadmin

import java.net.URI

internal object RepiOfflinePolicy {
    const val ORIGIN="https://repi-offline.invalid"
    const val ENTRY="$ORIGIN/index.html"
    const val MAX_IMPORT_BYTES=384*1024
    const val MAX_IMPORT_FILES=4
    private val names=setOf("index.html","style.css","theme.css","theme.js","app.js","lab.js","workspace.js","navigation.js")
    fun asset(url:String,method:String):String? {
        if(method!="GET")return null
        return try {
            val u=URI(url)
            if(u.scheme!="https"||u.host!="repi-offline.invalid"||u.port!=-1||u.rawUserInfo!=null||
                u.rawQuery!=null||u.rawFragment!=null)return null
            val path=u.rawPath
            if(path==null||!path.startsWith("/"))return null
            val name=path.removePrefix("/")
            name.takeIf{it in names}
        }catch(_:Exception){null}
    }
}
