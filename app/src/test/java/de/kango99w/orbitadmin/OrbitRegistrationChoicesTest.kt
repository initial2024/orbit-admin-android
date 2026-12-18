package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class OrbitRegistrationChoicesTest {
    @Test fun searchesAndDeduplicatesReturnedServerScopedRecords() {
        val rows = JSONArray()
        for (i in 0..22) rows.put(JSONObject().put("id","fixture-$i").put("service","Service $i").put("mailbox_source",if(i==22)"GitHub" else ""))
        rows.put(JSONObject().put("id","/bad").put("service","GitHub"))
        rows.put(JSONObject().put("id","fixture-22").put("service","duplicate"))
        val options = OrbitRegistrationChoices.read(rows)
        assertEquals(23,options.size)
        assertEquals(listOf("fixture-22"),OrbitRegistrationChoices.search(options," github ").map { it.id })
        assertEquals("Service 22", OrbitRegistrationChoices.search(options,"Service 22").single().service)
    }
}
