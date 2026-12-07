package com.pdynooo.drinkupforest.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

// tests/widget/sync.test.mjs 와 같은 시험값
class SyncTest {
    private val T = Instant.parse("2026-12-07T01:00:00Z").toEpochMilli()
    private fun e(id: String, ml: Int, t: Long, u: String? = null) = Drink(id, ml, t, u)
    private fun iso(t: Long) = Instant.ofEpochMilli(t).toString()

    @Test fun `서버 줄 합치기 - 새 기록은 더하고 같은 id 는 바꾸고 deleted 는 뺀다`() {
        val log = mapOf("2026-12-07" to listOf(e("a", 250, T), e("b", 250, T + 60_000)))
        val out = mergeRows(log, listOf(
            Row("b", "2026-12-07", iso(T + 60_000), 500),
            Row("a", "2026-12-07", iso(T), 250, deleted = true),
            Row("c", "2026-12-07", "2026-12-07T00:30:00.123456+00:00", 125),
        ))
        assertEquals(listOf("c" to 125, "b" to 500), out.getValue("2026-12-07").map { it.id to it.ml })
        assertEquals(2, log.getValue("2026-12-07").size)
    }

    @Test fun `같은 줄을 두 번 합쳐도 결과가 같다`() {
        val rows = listOf(Row("x", "2026-12-06", iso(T), 250))
        val once = mergeRows(emptyMap(), rows)
        assertEquals(once, mergeRows(once, rows))
    }

    @Test fun `아직 안 올린 로컬 변경은 서버 줄로 덮지 않는다`() {
        val out = mergeRows(mapOf("2026-12-07" to emptyList()), listOf(Row("a", "2026-12-07", iso(T), 250)), mapOf("a" to true))
        assertEquals(emptyList<Drink>(), out.getValue("2026-12-07"))
    }

    @Test fun `계정을 바꿔 로그인하면 다른 계정 기록은 빼고 이 계정 것과 로그아웃 중 기록만 올린다`() {
        val got = mergeRows(emptyMap(), listOf(Row("a1", "2026-12-07", iso(T), 250)), emptyMap(), "A")
        assertEquals("A", got.getValue("2026-12-07")[0].u)
        val log = mapOf("2026-12-07" to got.getValue("2026-12-07") + e("off", 125, T + 1), "2026-12-06" to listOf(e("a2", 250, T - 86_400_000, "A")))
        val asB = forAccount(log, "B")
        assertEquals(listOf("2026-12-07"), asB.log.keys.toList())
        assertEquals(listOf("2026-12-07" to "off"), asB.mine.map { (k, x) -> k to x.id })
        assertEquals(listOf("a1", "a2", "off"), forAccount(log, "A").mine.map { it.second.id }.sorted())
    }

    @Test fun `설정은 범위 안 숫자만 받는다`() {
        val s = applySettings(AppState(), Json.parseToJsonElement("""{"goal":2500,"cup":"999","every":9999,"workH":7.5,"lunchH":0,"skin":"white"}"""))
        assertEquals(listOf(2500, 250, 60), listOf(s.goal, s.cup, s.every))
        assertEquals(7.5, s.workH, 0.0); assertEquals(0.0, s.lunchH, 0.0)
        assertEquals(setOf("cup", "every", "from", "goal", "lunchH", "to", "workH"), pickSettings(s).keys)
        assertEquals("""{"goal":2500,"cup":250,"every":60,"from":10,"to":19,"workH":7.5,"lunchH":0}""", pickSettings(s).toString())
    }

    @Test fun `출근 기록 검사`() {
        assertEquals(Work(T, true), validWork(Json.parseToJsonElement("""{"in":$T,"told":1,"x":1}""")))
        assertNull(validWork(Json.parseToJsonElement("""{"in":"x"}""")))
        assertNull(validWork(null))
        assertEquals(Work(T, false), validWork(workJson(Work(T, false)) as JsonObject))
        // 퇴근 · 야근(#23): 위젯 sync.test.mjs 와 같은 값
        assertEquals(Work(T, false, true, HOUR, T + 5), validWork(Json.parseToJsonElement("""{"in":$T,"out":${T + 5},"ext":$HOUR,"soon":1}""")))
        assertEquals(Work(T), validWork(Json.parseToJsonElement("""{"in":$T,"out":${T - 5},"ext":${99 * HOUR}}""")))
        val full = Work(T, true, true, 2 * HOUR, T + 9 * HOUR)
        assertEquals(full, validWork(workJson(full) as JsonObject))
    }

    @Test fun `PKCE challenge 는 RFC 7636 부록 B 값과 같다`() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        assertEquals(43, Pkce.verifier().length)
    }

    @Test fun `돌아온 주소에서 code 오류를 읽는다`() {
        assertEquals(Callback("abc123", null), parseCallback("dufa-auth://callback?code=abc123"))
        assertEquals(Callback(null, "user denied"), parseCallback("dufa-auth://callback#error=access_denied&error_description=user+denied"))
    }

    @Test fun `서버 시각 읽기 uuid 모양 줄 만들기`() {
        assertEquals(T + 123, isoMs("2026-12-07T01:00:00.123456+00:00"))
        assert(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$").matches(uuid()))
        assertEquals(Row("a", "2026-12-07", "2026-12-07T01:00:00.000Z", 250, true), toRow("2026-12-07", e("a", 250, T), true))
        assertEquals("""{"id":"a","day":"2026-12-07","t":"2026-12-07T01:00:00.000Z","ml":250,"deleted":false}""", DufaJson.encodeToString(Row.serializer(), toRow("2026-12-07", e("a", 250, T))))
    }
}
