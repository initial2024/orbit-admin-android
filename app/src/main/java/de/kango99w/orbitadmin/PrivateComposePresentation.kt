package de.kango99w.orbitadmin

/** Local compose summaries; metadata is advisory, streaming byte limits remain authoritative. */
internal object PrivateComposePresentation {
    fun recipients(value:String):List<String> = value.split(',', ';', '\n').map{it.trim()}.filter{it.isNotBlank()}
    fun recipientCount(value:String):Int=recipients(value).size
    fun recipientSummary(value:String):String=recipients(value).joinToString("\n")
    fun scheduleError(value:String,hasAttachments:Boolean,now:Long):String? {
        if(value.isBlank())return null
        if(hasAttachments)return "定时发送不能附加文件。"
        val at=try{java.time.Instant.parse(value.trim()).toEpochMilli()}catch(_:Exception){return "请输入有效的 UTC ISO 时间。"}
        return if(at<now+60_000 || at>now+30L*24*60*60*1000) "定时发送需在未来 1 分钟至 30 天内。" else null
    }
    fun attachments(sizes:List<Long>):String {
        val valid=sizes.all{it in 1..(5L*1024*1024)}
        val count="${sizes.size}/3 个附件"
        if(sizes.isEmpty())return "$count · 上限 5 MiB"
        if(!valid)return "$count · 大小待核实（上限 5 MiB）"
        val bytes=sizes.sum()
        if(bytes>5L*1024*1024)return "$count · 超过 5 MiB"
        return "$count · "+String.format(java.util.Locale.ROOT,"%.2f MiB",bytes/1048576.0)+" / 5 MiB"
    }
}
