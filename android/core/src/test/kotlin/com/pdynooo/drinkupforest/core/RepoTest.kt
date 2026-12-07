package com.pdynooo.drinkupforest.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemKV : KeyValue {
    val m = mutableMapOf<String, String>()
    override fun get(key: String) = m[key]
    override fun set(key: String, value: String?) { if (value == null) m -= key else m[key] = value }
}

/** 가짜 서버: 보낸 요청을 모으고, 경로마다 정한 답을 준다 */
class FakeHttp(val answer: (String, String) -> HttpResult) : Http {
    val calls = mutableListOf<Triple<String, String, String?>>()
    override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult {
        calls += Triple(method, url, body); return answer(method, url)
    }
}

class RepoTest {
    private var now = at(7, 10)
    private val tokenBody = """{"access_token":"A1","refresh_token":"R1","expires_in":3600,"user":{"id":"U","email":"me@test"}}"""

    @Test fun `마시고 되돌리기는 저장소에 남고 다시 열어도 같다`() {
        val kv = MemKV()
        val r = Repo(kv, FakeHttp { _, _ -> HttpResult(500, "") }, { now }, SEOUL)
        r.drink(250); now += 1000; r.drink(125)
        assertEquals(375, today(r.state, now, SEOUL))
        r.undo()
        assertEquals(250, today(Repo(kv, clock = { now }, zone = SEOUL).state, now, SEOUL))
        assertTrue("로그아웃 중에는 올릴 목록을 만들지 않는다", r.sync.pending.isEmpty())
    }

    @Test fun `로그인하면 이 기기 기록을 올리고 받은 기록을 합친다`() {
        val http = FakeHttp { m, u -> when {
            u.contains("/auth/v1/token") -> HttpResult(200, tokenBody)
            m == "POST" && u.contains("drinks") -> HttpResult(201, "")
            m == "GET" && u.contains("drinks") -> HttpResult(200, """[{"id":"srv","day":"2026-12-07","t":"2026-12-07T00:30:00+00:00","ml":500,"deleted":false,"updated_at":"2026-12-07T01:00:00.5+00:00"}]""")
            m == "GET" && u.contains("settings") -> HttpResult(200, "[]")
            m == "POST" && u.contains("settings") -> HttpResult(201, """[{"updated_at":"2026-12-07T01:00:01+00:00"}]""")
            else -> HttpResult(404, "")
        } }
        val r = Repo(MemKV(), http, { now }, SEOUL)
        r.drink(250)
        assertNull(r.finishSignIn("dufa-auth://callback?code=c1", "v1"))
        assertEquals("U", r.auth!!.uid)
        assertEquals(750, today(r.state, now, SEOUL))
        assertTrue(r.state.log.getValue("2026-12-07").all { it.u == "U" })
        assertTrue(r.sync.pending.isEmpty())
        assertEquals("2026-12-07T01:00:01+00:00", r.sync.settingsAt)   // 계정에 설정이 없어 이 기기 설정을 올렸다
        val pkce = http.calls.first { it.second.contains("grant_type=pkce") }.third!!
        assertTrue(pkce.contains("\"auth_code\":\"c1\"") && pkce.contains("\"code_verifier\":\"v1\""))
    }

    @Test fun `refresh 가 거절되면 로그아웃하고 기록은 남긴다`() {
        var refuse = false
        val http = FakeHttp { _, u -> when {
            u.contains("grant_type=refresh_token") && refuse -> HttpResult(400, """{"error_description":"Invalid Refresh Token"}""")
            u.contains("/auth/v1/token") -> HttpResult(200, tokenBody)
            u.contains("settings") && u.contains("select") -> HttpResult(200, "[]")
            u.contains("settings") -> HttpResult(201, """[{"updated_at":"2026-12-07T01:00:01+00:00"}]""")
            u.contains("drinks") && u.contains("select") -> HttpResult(200, "[]")
            else -> HttpResult(201, "")
        } }
        val r = Repo(MemKV(), http, { now }, SEOUL)
        r.finishSignIn("dufa-auth://callback?code=c1", "v1")
        r.drink(250)
        refuse = true; now += 2 * HOUR
        assertEquals(false, r.syncNow())
        assertNull(r.auth)
        assertEquals("다시 로그인해 주세요", r.message)
        assertEquals(250, today(r.state, now, SEOUL))
    }

    @Test fun `출근하면 서버로 가는 설정에 출근 시각이 실린다`() {
        val http = FakeHttp { m, u -> when {
            u.contains("/auth/v1/token") -> HttpResult(200, tokenBody)
            m == "POST" && u.contains("settings") -> HttpResult(201, """[{"updated_at":"2026-12-07T01:00:01+00:00"}]""")
            m == "GET" -> HttpResult(200, "[]")
            else -> HttpResult(201, "")
        } }
        val r = Repo(MemKV(), http, { now }, SEOUL)
        r.finishSignIn("dufa-auth://callback?code=c1", "v1")
        r.punchIn(); assertTrue(r.syncNow())
        val body = http.calls.last { it.first == "POST" && it.second.contains("settings") }.third!!
        assertTrue(body, body.contains("\"work\":{\"in\":$now"))
        r.punchCancel(); r.syncNow()
        assertTrue(http.calls.last { it.first == "POST" && it.second.contains("settings") }.third!!.contains("\"work\":null"))
    }

    @Test fun `퇴근 야근 퇴근 취소가 상태와 서버 본문에 남는다`() {
        var t = now
        val http = FakeHttp { m, u -> when {
            u.contains("/auth/v1/token") -> HttpResult(200, tokenBody)
            m == "POST" && u.contains("settings") -> HttpResult(201, """[{"updated_at":"2026-12-07T01:00:01+00:00"}]""")
            m == "GET" -> HttpResult(200, "[]")
            else -> HttpResult(201, "")
        } }
        val r = Repo(MemKV(), http, { t }, SEOUL)
        r.finishSignIn("dufa-auth://callback?code=c1", "v1")
        r.punchIn(); val plan = planOut(r.state, r.state.work!!)
        t = plan + 5 * 60_000; r.overtime()
        assertEquals(plan + 5 * 60_000 + HOUR, planOut(r.state, r.state.work!!))
        t += 30 * 60_000; r.punchOut()
        assertEquals(t, r.state.work!!.out); assertEquals(35 * 60_000L, overtimeMs(r.state, t + HOUR))
        r.overtime(); assertEquals(t, r.state.work!!.out)            // 퇴근한 뒤 야근은 무시
        assertTrue(r.syncNow())
        val body = http.calls.last { it.first == "POST" && it.second.contains("settings") }.third!!
        assertTrue(body, body.contains("\"out\":$t"))
        r.unpunchOut(); assertNull(r.state.work!!.out); assertTrue(r.state.work!!.told)
    }

    @Test fun `로그인 중에 기기에서 바꾸면 맞추기를 예약하고, 맞추기 결과로는 예약하지 않는다`() {
        val http = FakeHttp { m, u -> when {
            u.contains("/auth/v1/token") -> HttpResult(200, tokenBody)
            m == "POST" && u.contains("settings") -> HttpResult(201, """[{"updated_at":"2026-12-07T01:00:01+00:00"}]""")
            m == "GET" -> HttpResult(200, "[]")
            else -> HttpResult(201, "")
        } }
        val r = Repo(MemKV(), http, { now }, SEOUL)
        var asked = 0; r.onDirty = { asked++ }
        r.drink(250); assertEquals("로그아웃 중에는 예약하지 않는다", 0, asked)
        r.finishSignIn("dufa-auth://callback?code=c1", "v1"); assertEquals(0, asked)
        r.drink(250); r.punchIn(); r.updateSettings { it.copy(goal = 2100) }; r.undo()
        assertEquals(4, asked)
        r.syncNow(); r.setWarned(1); assertEquals(4, asked)
    }

    @Test fun `설정을 바꾸면 물 알림 단계를 처음부터 센다`() {
        val r = Repo(MemKV(), clock = { now }, zone = SEOUL)
        r.setWarned(2); r.updateSettings { it.copy(every = 30) }
        assertEquals(0, r.state.warned)
    }

    @Test fun `설정 범위 밖 값은 받지 않는다`() {
        val r = Repo(MemKV(), clock = { now }, zone = SEOUL)
        r.updateSettings { it.copy(goal = 99999, cup = 300) }
        assertEquals(2000, r.state.goal); assertEquals(300, r.state.cup)
    }
}
