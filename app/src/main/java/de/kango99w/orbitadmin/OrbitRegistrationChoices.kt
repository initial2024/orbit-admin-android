package de.kango99w.orbitadmin

import org.json.JSONArray

internal data class OrbitRegistrationChoice(val id: String, val service: String, val source: String)

/** Decode existing server-scoped choices only. Never invent a source, subject, or account. */
internal object OrbitRegistrationChoices {
    fun read(rows: JSONArray?): List<OrbitRegistrationChoice> =
        (0 until minOf(rows?.length() ?: 0, 100)).mapNotNull { i ->
            val row = rows?.optJSONObject(i) ?: return@mapNotNull null
            val id = row.optString("id").takeIf(AdminNativeModels::validId) ?: return@mapNotNull null
            fun clean(key: String) = if (row.isNull(key)) "" else row.optString(key)
                .filterNot { it.isISOControl() }.trim().take(120)
            OrbitRegistrationChoice(id, clean("service").ifBlank { "未命名平台" }, clean("mailbox_source"))
        }.distinctBy { it.id }

    fun search(options: List<OrbitRegistrationChoice>, query: String): List<OrbitRegistrationChoice> {
        val term = query.trim()
        return if (term.isEmpty()) options else options.filter {
            it.service.contains(term, ignoreCase = true) || it.source.contains(term, ignoreCase = true)
        }
    }
}
