package com.pdynooo.drinkupforest.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// 출퇴근 계산. widget/index.html 의 @worktime 블록과 같은 규칙이다(시험: WorkTimeTest)

const val HOUR = 3_600_000L
const val DAY = 24 * HOUR

fun dayKey(t: Long, zone: ZoneId = ZoneId.systemDefault()): String = Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toString()

/** 근무 + 점심 시간(ms). 근무가 0 이하면 8시간으로 본다 */
fun shiftMs(s: AppState): Long = (((if (s.workH > 0) s.workH else 8.0) + maxOf(0.0, s.lunchH)) * HOUR).toLong()

data class Punch(val `in`: Long, val out: Long)

/** 지금 유효한 출근 기록. 오늘 눌렀거나, 전날 눌렀어도 아직 퇴근 전이면(밤샘) 유효하다 */
fun punchOf(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Punch? {
    val w = s.work ?: return null
    if (w.`in` <= 0) return null
    val out = w.`in` + shiftMs(s)
    return if (dayKey(w.`in`, zone) == dayKey(now, zone) || now < out) Punch(w.`in`, out) else null
}

data class WorkWindow(val from: Long, val to: Long, val punched: Boolean)

/** 물 알림 · 숲 마름 · 「지금쯤이면」이 쓰는 업무 시간. 출근을 안 눌렀으면 설정의 기본 업무 시간 */
fun workWindow(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): WorkWindow {
    punchOf(s, now, zone)?.let { return WorkWindow(it.`in`, it.out, true) }
    val day: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val at = { h: Int -> day.atStartOfDay(zone).plusHours(h.toLong()).toInstant().toEpochMilli() }
    return WorkWindow(at(s.from), at(s.to), false)
}

/** 퇴근 알림을 지금 보낼지: 출근했고, 퇴근 시각이 지났고, 아직 안 보냈고, 지난 지 3시간 안 */
fun offDue(s: AppState, now: Long): Boolean {
    val w = s.work ?: return false
    if (w.`in` <= 0 || w.told) return false
    val out = w.`in` + shiftMs(s)
    return now >= out && now - out < 3 * HOUR
}

/** 퇴근 알림을 걸 시각. 알릴 게 없으면 null */
fun offAlarmAt(s: AppState, now: Long): Long? {
    val w = s.work ?: return null
    if (w.`in` <= 0 || w.told) return null
    val out = w.`in` + shiftMs(s)
    return if (now - out < 3 * HOUR) out else null
}
