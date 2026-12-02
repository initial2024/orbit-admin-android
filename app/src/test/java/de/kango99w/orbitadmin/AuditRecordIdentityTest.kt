package de.kango99w.orbitadmin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AuditRecordIdentityTest {
    @Test fun exactDuplicatesCollapseButDistinctSourcesAndIdsSurvive() {
        val data = JSONObject("""{"records":[
          {"address":"hello@example.com","source":"one","reserved":true},
          {"address":"hello@example.com","source":"one","reserved":true},
          {"address":"hello@example.com","source":"two","reserved":true},
          {"address":"hello@example.com","source":"one","reserved":false}
        ]}""")
        val rows=AdminManagementModels.recordedAddresses(data)
        assertEquals(3,rows.size)
        assertEquals(3,rows.map { it.presentationKey() }.distinct().size)
        assertEquals(rows[0].presentationKey(),rows[0].copy().presentationKey())
    }

    @Test fun compositeKeyIsUnambiguousEvenWithDelimiterInSource() {
        val a=AdminRecordedAddress("a@example.com","1:x|2",false)
        val b=a.copy(source="1:x|2:",reserved=true)
        assertNotEquals(a.presentationKey(),b.presentationKey())
        assertNotEquals(a.presentationKey(),a.copy(externalId="abcdef01").presentationKey())
    }

    @Test fun glyphCatalogAndOffersUseUniqueServerIds() {
        val status=JSONObject("""{"catalog":[{"id":"one"},{"id":"one"},{"id":"two"}],
          "shop":{"items":[{"id":"one","price_points":10},{"id":"one","price_points":20}]}}""")
        val result=NativeGlyphModels.read(status)
        assertEquals(listOf("one","two"),result.catalog.map { it.id })
        assertEquals(1,result.shop.size)
    }
}
