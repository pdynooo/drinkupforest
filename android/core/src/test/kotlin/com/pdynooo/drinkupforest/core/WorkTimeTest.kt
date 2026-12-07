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
        assertEquals(at(7, 18), offAlarmAt(s, at(7, 10)))
        assertNull(offAlarmAt(s.copy(work = Work(at(7, 9), told = true)), at(7, 10)))
    }

    @Test fun `취소하면 알림 없음 3시간 넘게 지난 퇴근은 알리지 않음`() {
        assertFalse(offDue(base, at(7, 18)))
        assertFalse(offDue(base.copy(work = Work(at(7, 9))), at(7, 21, 1)))
        assertNull(offAlarmAt(base.copy(work = Work(at(7, 9))), at(7, 21, 1)))
    }
}
