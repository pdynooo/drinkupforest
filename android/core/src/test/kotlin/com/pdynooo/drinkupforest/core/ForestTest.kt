package com.pdynooo.drinkupforest.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForestTest {
    private val s0 = AppState(goal = 2000, cup = 250, every = 60, from = 10, to = 19)
    private fun withDrink(s: AppState, t: Long, ml: Int = 250) = s.copy(log = mapOf(dayKey(t, SEOUL) to listOf(Drink("a", ml, t))), last = t)

    @Test fun `간격 안에서는 싱싱하고 그 뒤 3배 동안 마른다`() {
        val s = withDrink(s0, at(7, 10))
        assertEquals(0.0, wilt(s, at(7, 11), SEOUL), 1e-9)
        assertEquals(0.5, wilt(s, at(7, 12, 30), SEOUL), 1e-9)
        assertEquals(1.0, wilt(s, at(7, 16), SEOUL), 1e-9)
        assertEquals(3, stageOf(0.5))
    }

    @Test fun `업무 시간 밖은 마르지 않는다`() {
        assertEquals(0.0, dryMinutes(s0, at(7, 9), SEOUL), 1e-9)
    }

    @Test fun `다음 물 알림 시각`() {
        assertEquals(at(7, 11), nextAt(withDrink(s0, at(7, 10)), at(7, 10, 30), SEOUL))
        assertEquals(at(7, 11), nextAt(s0, at(7, 9), SEOUL))          // 업무 시작 전 → 시작 + 간격
        assertNull(nextAt(s0.copy(every = 0), at(7, 12), SEOUL))     // 알림 꺼짐
        assertNull(nextAt(withDrink(s0, at(7, 10), 2000), at(7, 12), SEOUL))   // 목표 채움
        assertNull(nextAt(withDrink(s0, at(7, 18, 30)), at(7, 18, 40), SEOUL)) // 업무 끝난 뒤
    }

    @Test fun `물 알림은 간격이 지났을 때 한 번, 시듦 단계가 오를 때마다 한 번`() {
        val s = withDrink(s0, at(7, 10))
        assertNull(waterNudge(s, at(7, 10, 59), SEOUL))
        assertEquals(1, waterNudge(s, at(7, 11), SEOUL))
        assertNull(waterNudge(s.copy(warned = 1), at(7, 11), SEOUL))
        assertEquals(4, waterNudge(s.copy(warned = 1), at(7, 12, 30), SEOUL))
    }

    @Test fun `컵 리터 글자`() {
        assertEquals("½컵", fmtC(125, 250)); assertEquals("1½컵", fmtC(375, 250)); assertEquals("2컵", fmtC(500, 250))
        assertEquals("1.5L", fmtL(1500)); assertEquals("2L", fmtL(2000)); assertEquals("750ml", fmtL(750))
        // 위젯 toFixed 와 같은 반올림(이진 오차 그대로)
        assertEquals(listOf("1.1L", "1.9L", "2L", "1.3L"), listOf(1150, 1950, 2050, 1250).map(::fmtL))
    }

    @Test fun `숲 그림 이름`() {
        assertEquals("f_0_0", frameName(s0, at(7, 9), SEOUL))
        assertEquals("f_56_0", frameName(withDrink(s0, at(7, 10), 1100), at(7, 10, 30), SEOUL))
    }
}

class NudgeAlarmTest {
    private val s0 = AppState(goal = 2000, cup = 250, every = 60, from = 10, to = 19)
    private fun at10(s: AppState) = s.copy(log = mapOf(dayKey(at(7, 10), SEOUL) to listOf(Drink("a", 250, at(7, 10)))), last = at(7, 10))

    @Test fun `알렸으면 지금이 아니라 다음 시듦 단계 시각에 건다`() {
        val s = at10(s0)
        assertEquals(at(7, 11), nudgeAlarmAt(s, at(7, 10, 30), SEOUL))
        assertEquals(at(7, 11, 30), nudgeAlarmAt(s, at(7, 11, 30), SEOUL))       // 간격이 지났는데 아직 안 알림 → 지금
        val warned = s.copy(warned = 1)
        // stage 1(0.01) 이 오는 때: 간격 60분 + 0.01 × 180분 = 61.8분 뒤
        val t = nudgeAlarmAt(warned, at(7, 11, 1), SEOUL)!!
        assertTrue(t in at(7, 10) + (61.8 * 60_000).toLong()..at(7, 10) + (61.8 * 60_000).toLong() + 2000)
        assertEquals(2, waterNudge(warned, t, SEOUL))          // 그 시각이 되면 정말 알린다
        assertNull(waterNudge(warned, t - 2000, SEOUL))
    }

    @Test fun `모든 단계를 알렸거나 업무가 끝나면 걸지 않는다`() {
        assertNull(nudgeAlarmAt(at10(s0).copy(warned = 6), at(7, 17), SEOUL))
        assertNull(nudgeAlarmAt(at10(s0).copy(warned = 1, last = at(7, 18, 30)), at(7, 18, 40), SEOUL))
    }

    @Test fun `알람 시각을 따라가면 단계마다 한 번씩만 울린다`() {
        var s = at10(s0); var now = at(7, 10, 5); var fired = 0
        repeat(20) {
            val a = nudgeAlarmAt(s, now, SEOUL) ?: return@repeat
            now = a
            waterNudge(s, now, SEOUL)?.let { s = s.copy(warned = it); fired++ }
            now += 1   // 알람이 울린 바로 뒤에 다시 계산
        }
        assertEquals(6, fired)   // 간격 1번 + 시듦 단계 5번
    }
}
