package de.kango99w.orbitadmin
import org.junit.Assert.*
import org.junit.Test
class RepiOfflinePolicyTest {
 @Test fun exactAssetsOnly(){
    assertEquals("index.html",RepiOfflinePolicy.asset(RepiOfflinePolicy.ENTRY,"GET"))
    assertEquals("theme.js",RepiOfflinePolicy.asset(RepiOfflinePolicy.ORIGIN+"/theme.js","GET"))
    for(url in listOf("https://example.com/index.html","http://repi-offline.invalid/index.html",
      "https://repi-offline.invalid:443/index.html","https://user@repi-offline.invalid/index.html",
      RepiOfflinePolicy.ENTRY+"?x=1",RepiOfflinePolicy.ENTRY+"#x",
      RepiOfflinePolicy.ORIGIN+"/../index.html",RepiOfflinePolicy.ORIGIN+"/%69ndex.html",
      RepiOfflinePolicy.ORIGIN+"/private-client.js","file:///android_asset/repi/index.html",
      "content://mail/messages","https://repi-offline.invalid.evil/index.html"))
        assertNull(url,RepiOfflinePolicy.asset(url,"GET"))
    assertNull(RepiOfflinePolicy.asset(RepiOfflinePolicy.ENTRY,"POST"))
 }
}
