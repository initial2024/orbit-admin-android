package de.kango99w.orbitadmin

import java.util.Locale

/** Client UX only; the server remains authoritative for availability and authorization. */
object AdminPrivatePrefixPolicy {
    private val reserved = setOf("admin","administrator","root","postmaster","abuse",
        "support","security","hostmaster","webmaster","noreply","no-reply","mailer-daemon")
    fun valid(value:String):Boolean {
        val local=value.trim().lowercase(Locale.ROOT)
        if(local.isEmpty()) return true
        if(local in reserved) return false
        return local.matches(Regex("^[a-z0-9]{1,2}$")) ||
            local.matches(Regex("^[a-z0-9_-]{3,32}$")) ||
            (local.length in 3..32 && !local.contains("..") &&
                local.matches(Regex("^[a-z0-9][a-z0-9._-]*[a-z0-9]$")))
    }
    fun failure(status:Int, error:String?):String = when(error) {
        "PIETERJ_LOCAL_PART_INVALID" -> "服务器拒绝该前缀。请检查格式、保留字，或短前缀功能是否已启用。"
        "PIETERJ_ADDRESS_EXISTS" -> "该邮箱地址已存在，请返回列表查找。"
        "ADMIN_MAIL_DOMAIN_INVALID" -> "该域名已不可用，请刷新管理员域名列表。"
        else -> when(status) {
            401 -> "管理员会话已失效，请重新核验。"
            404 -> "创建接口未找到，请刷新会话和服务状态（HTTP 404）。"
            else -> "管理员创建邮箱失败（HTTP ${status}；${error ?: "UNKNOWN"}）。"
        }
    }
}
