package de.kango99w.orbitadmin

/** Local compose seed only: no network, no inferred Reply-To or original sending identity. */
internal data class PrivateMailSeed(val to:String,val subject:String,val body:String)
internal object PrivateMailQuickAction {
    fun subject(raw:String,prefix:String):String {
        val clean=raw.filterNot{it.isISOControl()}.trim()
        return (if(clean.startsWith(prefix,ignoreCase=true)) clean else "$prefix $clean").take(200)
    }
    fun reply(sender:String,originalSubject:String):PrivateMailSeed? {
        val contact=PrivateContactPolicy.fromSender(sender)?:return null
        return PrivateMailSeed(contact.email,subject(originalSubject,"Re:"),"")
    }
    fun forward(sender:String,originalSubject:String,plain:String):PrivateMailSeed? {
        if(plain.isBlank())return null
        val safeSender=sender.filterNot{it.isISOControl()}.take(500)
        val safeSubject=originalSubject.filterNot{it.isISOControl()}.take(200)
        val header="\n\n--- 转发邮件（纯文本） ---\n发件人：$safeSender\n主题：$safeSubject\n\n"
        val limit=18000
        val body=header+plain.take(limit)+(if(plain.length>limit)"\n[原文预填已截断，请核对]" else "")
        return PrivateMailSeed("",subject(originalSubject,"Fwd:"),body)
    }
}
