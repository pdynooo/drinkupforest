package com.pdynooo.drinkupforest.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    }

    @Test fun `숲 그림 이름`() {
        assertEquals("f_0_0", frameName(s0, at(7, 9), SEOUL))
        assertEquals("f_56_0", frameName(withDrink(s0, at(7, 10), 1100), at(7, 10, 30), SEOUL))
    }
}
