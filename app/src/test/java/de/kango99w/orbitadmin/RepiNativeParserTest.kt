package de.kango99w.orbitadmin

import org.junit.Assert.*
import org.junit.Test

class RepiNativeParserTest {
    private fun report(candles:String="[]",execution:String="DISABLED",symbol:String="DEMO-A")="""
        {"execution":"$execution","market":{"mode":"HISTORICAL","source":"fixture","as_of":"2026-12-09T10:00:00Z","collection_status":"OK","market":{"coverage_pct":100,"score":72,"regime":"MIXED"},"ranked":[{"symbol":"$symbol","score":70,"veto":["UNKNOWN"],"chart":{"candles":$candles}}],"observation_pool":["$symbol"]},"sec":{"status":"NOT_REQUESTED"}}
    """.trimIndent()
    private val first="""{"end":"2026-12-09T09:00:00Z","open":10,"high":12,"low":9,"close":11,"volume":500}"""
    private val second="""{"end":"2026-12-09T10:00:00Z","open":11,"high":13,"low":10,"close":12,"volume":800}"""
    @Test fun validReportParsesNativeCandleAndRiskFields(){
        val r=RepiNativeParser.parse(report("[$first,$second]"))
        assertEquals("HISTORICAL",r.mode)
        assertEquals("100.00",r.coverage)
        assertEquals(listOf("UNKNOWN"),r.rows.single().veto)
        assertEquals(12.0,r.rows.single().candles.last().close,0.0)
        assertEquals(listOf("DEMO-A"),r.pool)
    }
    @Test fun rejectsFutureAndMalformedCandlesWithoutInventingData(){
        val future=second.replace("10:00:00Z","11:00:00Z")
        assertTrue(RepiNativeParser.parse(report("[$first,$future]")).rows.single().candles.isEmpty())
        assertTrue(RepiNativeParser.parse(report("[$second,$first]")).rows.single().candles.isEmpty())
        assertTrue(RepiNativeParser.parse(report("[$first,${second.replace("\"high\":13","\"high\":1")}]")).rows.single().candles.isEmpty())
    }
    @Test fun executionMustBeDisabled(){
        assertTrue(runCatching { RepiNativeParser.parse(report(execution="ENABLED")) }.isFailure)
    }
    @Test fun explicitNestedExecutionCannotOverrideDisabledEnvelope(){
        val root=org.json.JSONObject(report())
        root.getJSONObject("market").put("execution","ENABLED")
        assertTrue(runCatching{RepiNativeParser.parse(root.toString())}.isFailure)
        root.getJSONObject("market").put("execution","DISABLED")
        assertEquals("HISTORICAL",RepiNativeParser.parse(root.toString()).mode)
    }
    @Test fun acceptsSecOnlyWithoutFabricatedMarketValues(){
        val r=RepiNativeParser.parse("""{"execution":"DISABLED","market":{"collection_status":"NOT_REQUESTED"},"sec":{"status":"OK","filings":[]}}""")
        assertEquals("SEC_ONLY",r.mode)
        assertEquals("—",r.score)
        assertTrue(r.rows.isEmpty())
    }
    @Test fun rejectsUnknownObservationPoolReferences(){
        assertTrue(runCatching { RepiNativeParser.parse(report().replace("\"observation_pool\":[\"DEMO-A\"]","\"observation_pool\":[\"OTHER\"]")) }.isFailure)
    }
    @Test fun tokenQuotesStaySeparateAndRejectFutureOrCrossedQuotes(){
        val report=org.json.JSONObject(report(symbol="NVDAXUSDT"))
        val m=report.getJSONObject("market")
        m.put("source","Bybit V5 public spot API; event clearance not verified")
        m.put("mode","PUBLIC_SNAPSHOT")
        val row=m.getJSONArray("ranked").getJSONObject(0)
        val obs=org.json.JSONObject("""{"symbol":"NVDAXUSDT","quote_timestamp_quality":"RESPONSE_TIME_ONLY","available_at":"2026-12-09T10:00:00Z","observed_at":"2026-12-09T09:59:59Z","bid":"136.16","ask":"136.22","last":"136.21","xstock_multiplier":"1.00282"}""")
        row.put("risk_observation",obs)
        assertEquals("136.21",RepiNativeParser.parse(report.toString()).rows.single().quote.toMap()["最近成交 USDT"])
        obs.put("ask","135")
        assertTrue(RepiNativeParser.parse(report.toString()).rows.single().quote.isEmpty())
        obs.put("ask","136.22").put("available_at","2026-12-09T11:00:00Z")
        assertTrue(RepiNativeParser.parse(report.toString()).rows.single().quote.isEmpty())
        obs.put("available_at","2026-12-09T10:00:00Z")
        m.put("source","equity fixture")
        assertTrue(RepiNativeParser.parse(report.toString()).rows.single().quote.isEmpty())
    }
    @Test fun secMetadataOnlyValidatesOfficialLinkAndCutoff(){
        val fixture="""{"execution":"DISABLED","market":{"collection_status":"NOT_REQUESTED","as_of":"2026-12-10T00:00:00Z"},"sec":{"status":"COLLECTED","as_of":"2026-12-10T00:00:00Z","filings":[{"form":"10-Q","accession":"0001045810-26-000099","accepted_at":"2026-12-09T22:00:00Z","report_period":"2026-10-25","url":"https://www.sec.gov/Archives/edgar/data/1045810/000104581026000099/report.htm"}]}}"""
        val r=RepiNativeParser.parse(fixture)
        assertEquals("SEC_ONLY",r.mode)
        assertEquals("10-Q",r.filings.single().form)
        assertTrue(RepiNativeParser.parse(fixture.replace("www.sec.gov/","fake.example.com/")).filings.isEmpty())
        assertTrue(RepiNativeParser.parse(fixture.replace("2026-12-09T22:00:00Z","2026-12-11T00:00:00Z")).filings.isEmpty())
        assertTrue(r.rows.isEmpty())
    }
}
