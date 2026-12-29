package com.veyra.windows.data.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashReportTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `een uitzondering wordt een leesbaar rapport met frames`() {
        val error = IllegalStateException("de speler viel om")
        val record = CrashReportPolicy.record(
            throwable = error,
            appVersion = CrashReportPolicy.version("0.123.0", "45"),
            osVersion = "Windows 11",
            deviceModel = "amd64",
            now = 1_700_000_000_000L,
            id = "11111111-2222-3333-4444-555555555555",
        )
        assertEquals("0.123.0 (45)", record.appVersion)
        assertTrue(record.text.contains("Exception Type:      java.lang.IllegalStateException"))
        assertTrue(record.text.contains("de speler viel om"))
        assertTrue(record.frames.isNotEmpty())
    }

    @Test
    fun `het lichaam heeft versie platform en minimaal een woord of frame`() {
        val record = CrashRecord(
            id = "11111111-2222-3333-4444-555555555555",
            receivedAt = 1_700_000_000_000L,
            exceptionType = "java.lang.NullPointerException",
            terminationReason = "null\nmet regeleinde",
            signal = "",
            appVersion = "0.123.0 (45)",
            osVersion = "Windows 11",
            deviceModel = "amd64",
            stack = listOf("0   com.veyra.Test.run(Test.kt:12)"),
            frames = listOf(CrashFrame("Veyra", "com.veyra.Test.run", "Test.kt", 12)),
            text = "rapport",
        )
        val body = CrashUploadLogic.body(record, "windows")
        assertNotNull(body)
        assertEquals("windows", body!!.getString("platform"))
        assertEquals("0.123.0 (45)", body.getString("version"))
        assertEquals("11111111-2222-3333-4444-555555555555", body.getString("submission"))
        assertEquals("java.lang.NullPointerException", body.getString("exception"))
        assertTrue(body.getString("termination").contains("regeleinde"))
        assertEquals(1, body.getJSONArray("frames").length())
        assertEquals("Test.kt", body.getJSONArray("frames").getJSONObject(0).getString("file"))
        assertEquals(12, body.getJSONArray("frames").getJSONObject(0).getInt("line"))
    }

    @Test
    fun `zonder inhoud of met een onbekend platform gaat er niets weg`() {
        val empty = CrashRecord(
            id = "11111111-2222-3333-4444-555555555555",
            receivedAt = 0L,
            exceptionType = "",
            terminationReason = "",
            signal = "",
            appVersion = "0.123.0 (45)",
            osVersion = "",
            deviceModel = "",
            stack = emptyList(),
            frames = emptyList(),
            text = "",
        )
        assertNull(CrashUploadLogic.body(empty, "windows"))
        assertNull(CrashUploadLogic.body(empty.copy(exceptionType = "x"), "webos"))
    }

    @Test
    fun `de bewaarde lijst is begrensd en ontdubbeld`() {
        val store = CrashReportStore(temp.root.toPath().resolve("crashes.json"))
        fun record(index: Int) = CrashRecord(
            id = "11111111-2222-3333-4444-55555555555$index",
            receivedAt = index.toLong(),
            exceptionType = "fout",
            terminationReason = "t",
            signal = "",
            appVersion = "0.1.0 (1)",
            osVersion = "Windows",
            deviceModel = "pc",
            stack = emptyList(),
            text = "rapport $index",
        )
        repeat(8) { index -> assertTrue(store.add(record(index))) }
        assertEquals(CrashReportPolicy.maximumReports, store.reports().size)
        // Hetzelfde rapport twee keer is één crash, niet een tweede regel.
        assertTrue(!store.add(record(7)))
        store.removeAll()
        assertTrue(store.reports().isEmpty())
    }

    @Test
    fun `antwoorden worden hetzelfde gelezen als bij de metingen`() {
        assertEquals(CrashUploadLogic.Outcome.Accepted, CrashUploadLogic.classify(201))
        assertEquals(CrashUploadLogic.Outcome.Rejected, CrashUploadLogic.classify(422))
        assertEquals(CrashUploadLogic.Outcome.RetryAfter, CrashUploadLogic.classify(429, true))
        assertEquals(CrashUploadLogic.Outcome.Unavailable, CrashUploadLogic.classify(503))
        assertEquals(CrashUploadLogic.Outcome.Unsupported, CrashUploadLogic.classify(404))
    }

    @Test
    fun `logregels noemen versie tijd en bovenste frames`() {
        val record = CrashRecord(
            id = "11111111-2222-3333-4444-555555555555",
            receivedAt = 1_700_000_000_000L,
            exceptionType = "java.lang.IllegalStateException",
            terminationReason = "kapot",
            signal = "",
            appVersion = "0.123.0 (45)",
            osVersion = "Windows 11",
            deviceModel = "amd64",
            stack = (0 until 10).map { "$it   com.veyra.Klasse.methode$it(Bestand.kt:$it)" },
            frames = emptyList(),
            text = "",
        )
        val lines = CrashUploadLogic.logLines(record)
        assertTrue(lines.first().contains("0.123.0 (45)"))
        assertTrue(lines.first().contains("java.lang.IllegalStateException"))
        assertEquals(3, lines.size)
        assertTrue(lines[1].contains("stapel 0-7"))
        assertTrue(lines[2].contains("stapel 8-9"))
    }
}
