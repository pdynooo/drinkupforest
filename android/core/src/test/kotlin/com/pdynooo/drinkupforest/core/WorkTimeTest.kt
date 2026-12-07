package com.pdynooo.drinkupforest.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

// tests/widget/worktime.test.mjs 와 같은 시험값. 두 쪽 규칙이 어긋나면 여기서 깨진다
val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")
fun at(d: Int, h: Int, m: Int = 0): Long = LocalDateTime.of(2026, 12, d, h, m).atZone(SEOUL).toInstant().toEpochMilli()

class WorkTimeTest {
    private val base = AppState(from = 10, to = 19, workH = 8.0, lunchH = 1.0)

    @Test fun `09시12분 출근하면 근무 8 + 점심 1 로 18시12분 퇴근`() {
        assertEquals(at(7, 18, 12), punchOf(base.copy(work = Work(at(7, 9, 12))), at(7, 12), SEOUL)!!.out)
    }

    @Test fun `근무 점심 시간을 바꾸면 퇴근 시각이 따라 바뀐다`() {
        assertEquals((7.5 * HOUR).toLong(), shiftMs(base.copy(workH = 7.5, lunchH = 0.0)))
        assertEquals((9.5 * HOUR).toLong(), shiftMs(base.copy(workH = 8.0, lunchH = 1.5)))
        assertEquals(9 * HOUR, shiftMs(AppState()))
    }

    @Test fun `출근한 날 업무 시간은 출근 기록`() {
        assertEquals(WorkWindow(at(7, 8, 30), at(7, 17, 30), true), workWindow(base.copy(work = Work(at(7, 8, 30))), at(7, 11), SEOUL))
    }

    @Test fun `출근을 안 누른 날은 기본 업무 시간`() {
        assertEquals(WorkWindow(at(7, 10), at(7, 19), false), workWindow(base, at(7, 11), SEOUL))
    }

    @Test fun `날짜가 바뀌면 출근 기록이 비워진다`() {
        val s = base.copy(work = Work(at(7, 9)))
        assertNull(punchOf(s, at(8, 9), SEOUL))
        assertFalse(workWindow(s, at(8, 11), SEOUL).punched)
    }

    @Test fun `밤샘 22시 출근은 다음 날 7시 퇴근까지 유효`() {
        val s = base.copy(work = Work(at(7, 22)))
        assertEquals(at(8, 7), punchOf(s, at(8, 3), SEOUL)!!.out)
        assertNull(punchOf(s, at(8, 7, 1), SEOUL))
    }

    @Test fun `퇴근 알림은 한 번만`() {
        val s = base.copy(work = Work(at(7, 9)))
        assertFalse(offDue(s, at(7, 17, 59)))
        assertTrue(offDue(s, at(7, 18)))
        assertFalse(offDue(s.copy(work = Work(at(7, 9), told = true)), at(7, 18, 1)))
        assertEquals(at(7, 17, 50), offAlarmAt(s, at(7, 10)))   // 10분 전 알림부터(#23)
        assertNull(offAlarmAt(s.copy(work = Work(at(7, 9), told = true)), at(7, 10)))
    }

    @Test fun `취소하면 알림 없음 3시간 넘게 지난 퇴근은 알리지 않음`() {
        assertFalse(offDue(base, at(7, 18)))
        assertFalse(offDue(base.copy(work = Work(at(7, 9))), at(7, 21, 1)))
        assertNull(offAlarmAt(base.copy(work = Work(at(7, 9))), at(7, 21, 1)))
    }

    // ---------- 퇴근 · 야근 (#23). worktime.test.mjs 와 같은 값 ----------
    @Test fun `퇴근을 누르면 업무 시간이 그때 끝나고 퇴근 알림이 오지 않는다`() {
        val s = base.copy(work = Work(at(7, 9), out = at(7, 16, 30)))
        assertEquals(WorkWindow(at(7, 9), at(7, 16, 30), true), workWindow(s, at(7, 17), SEOUL))
        assertTrue(punchOf(s, at(7, 20), SEOUL)!!.done)
        assertFalse(offDue(s, at(7, 18))); assertFalse(soonDue(s, at(7, 17, 55)))
        assertEquals(0L, overtimeMs(s, at(7, 20)))
        assertNull(offAlarmAt(s, at(7, 17)))
    }

    @Test fun `10분 전 알림은 17시50분부터 정각 전까지 한 번`() {
        var s = base.copy(work = Work(at(7, 9)))
        assertFalse(soonDue(s, at(7, 17, 49))); assertTrue(soonDue(s, at(7, 17, 50)))
        assertFalse(soonDue(s, at(7, 18))); assertTrue(offDue(s, at(7, 18)))
        assertEquals(at(7, 17, 50), offAlarmAt(s, at(7, 12)))
        s = s.copy(work = s.work!!.copy(soon = true))
        assertFalse(soonDue(s, at(7, 17, 55)))
        assertEquals(at(7, 18), offAlarmAt(s, at(7, 17, 51)))
    }

    @Test fun `야근은 누를 때마다 1시간 미루고 미룬 시각에 다시 묻는다`() {
        var s = base.copy(work = Work(at(7, 9), told = true, soon = true))
        s = s.copy(work = withOvertime(s, at(7, 18, 5)))
        assertEquals(at(7, 19, 5), planOut(s, s.work!!))
        assertFalse(offDue(s, at(7, 19, 4))); assertFalse(soonDue(s, at(7, 18, 58)))
        assertTrue(offDue(s, at(7, 19, 5)))
        assertEquals(at(7, 19, 5), offAlarmAt(s, at(7, 18, 6)))
        s = s.copy(work = withOvertime(s, at(7, 18, 30)))
        assertEquals(at(7, 20, 5), planOut(s, s.work!!))
        assertEquals(at(7, 20, 5), workWindow(s, at(7, 19, 30), SEOUL).to)
    }

    @Test fun `10분 전에 야근을 누르면 예정 시각에서 1시간 미룬다`() {
        val s = base.copy(work = Work(at(7, 9), soon = true))
        assertEquals(at(7, 19), planOut(s, withOvertime(s, at(7, 17, 52))))
    }

    @Test fun `야근 시간은 근무와 점심이 끝난 뒤로 일한 만큼`() {
        assertEquals(HOUR + 40 * 60_000L, overtimeMs(base.copy(work = Work(at(7, 9), ext = 2 * HOUR, out = at(7, 19, 40))), at(7, 23)))
        assertEquals(30 * 60_000L, overtimeMs(base.copy(work = Work(at(7, 9))), at(7, 18, 30)))
    }

    @Test fun `밤샘 뒤 다음 날 아침에 퇴근하면 그날 동안 퇴근함으로 보인다`() {
        val s = base.copy(work = Work(at(7, 22), out = at(8, 6, 30)))
        assertTrue(punchOf(s, at(8, 12), SEOUL)!!.done)
        assertNull(punchOf(s, at(9, 9), SEOUL))
    }

    @Test fun `야근 시간 글자`() {
        assertEquals("1시간 40분", fmtDur(100 * 60_000L)); assertEquals("2시간", fmtDur(2 * HOUR)); assertEquals("35분", fmtDur(35 * 60_000L))
    }
}
