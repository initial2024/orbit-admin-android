package de.kango99w.orbitadmin

/** Local compose summaries; metadata is advisory, streaming byte limits remain authoritative. */
internal object PrivateComposePresentation {
    fun recipientCount(value:String):Int=value.split(',', ';', '\n').count{it.isNotBlank()}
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
