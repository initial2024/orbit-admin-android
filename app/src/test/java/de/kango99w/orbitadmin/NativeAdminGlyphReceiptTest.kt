package de.kango99w.orbitadmin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NativeAdminGlyphReceiptTest {
    private fun status():JSONObject=JSONObject()
        .put("checked_in_today",false)
        .put("points",0)
        .put("available_draws",0)
        .put("catalog",JSONArray())
        .put("collection",JSONObject())
        .put("shop",JSONObject().put("items",JSONArray()))

    @Test fun adminStatusDoesNotInventDataFromAnUnrelated200() {
        assertNull(NativeGlyphModels.readAdministrator(JSONObject()))
        assertNull(NativeGlyphModels.readAdministrator(status().put("error","WRONG_ROUTE")))
        assertNotNull(NativeGlyphModels.readAdministrator(status()))
    }

    @Test fun adminChangesNeedExactProof() {
        assertNull(NativeGlyphModels.readAdministrator(status(),"draw"))
        assertNull(NativeGlyphModels.readAdministrator(status().put("drawn",true),"draw"))
        assertNotNull(NativeGlyphModels.readAdministrator(status().put("drawn",true).put("glyph",JSONObject().put("id","synthetic-1")),"draw"))
        assertNotNull(NativeGlyphModels.readAdministrator(status().put("already_checked_in",true).put("checked_in_today",true),"checkin"))
        assertNotNull(NativeGlyphModels.readAdministrator(status().put("equipped",true).put("glyph",JSONObject().put("id","synthetic-1")),"equip","synthetic-1"))
        assertNull(NativeGlyphModels.readAdministrator(status().put("equipped",true).put("glyph",JSONObject().put("id","other")),"equip","synthetic-1"))
        assertNull(NativeGlyphModels.readAdministrator(status().put("purchased",true),"buy"))
        assertNull(NativeGlyphModels.readAdministrator(status(),"sell"))
    }
}
