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

const val SOON = 10 * 60_000L

/** 예정 퇴근 시각: 출근 + 근무 + 점심 + 야근으로 미룬 만큼 */
fun planOut(s: AppState, w: Work): Long = w.`in` + shiftMs(s) + maxOf(0L, w.ext)

/** out: 실제로 업무가 끝나는 때(퇴근 누른 시각, 아니면 예정 시각), done: 퇴근을 눌렀는지 */
data class Punch(val `in`: Long, val out: Long, val plan: Long = out, val done: Boolean = false)

/** 지금 유효한 출근 기록. 오늘 눌렀거나, 전날 눌렀어도 아직 퇴근 전이면(밤샘), 오늘 퇴근했으면 유효하다 */
fun punchOf(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Punch? {
    val w = s.work ?: return null
    if (w.`in` <= 0) return null
    val plan = planOut(s, w)
    val today = dayKey(now, zone)
    val ok = dayKey(w.`in`, zone) == today || (if (w.out != null) dayKey(w.out, zone) == today else now < plan)
    return if (ok) Punch(w.`in`, w.out ?: plan, plan, w.out != null) else null
}

data class WorkWindow(val from: Long, val to: Long, val punched: Boolean)

/** 물 알림 · 숲 마름 · 「지금쯤이면」이 쓰는 업무 시간. 출근을 안 눌렀으면 설정의 기본 업무 시간 */
fun workWindow(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): WorkWindow {
    punchOf(s, now, zone)?.let { return WorkWindow(it.`in`, it.out, true) }
    val day: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val at = { h: Int -> day.atStartOfDay(zone).plusHours(h.toLong()).toInstant().toEpochMilli() }
    return WorkWindow(at(s.from), at(s.to), false)
}

/** 야근 시간: 근무 + 점심이 끝난 뒤로 일한 만큼(퇴근했으면 퇴근 시각까지, 아니면 지금까지) */
fun overtimeMs(s: AppState, now: Long): Long {
    val w = s.work ?: return 0
    if (w.`in` <= 0) return 0
    return maxOf(0L, (w.out ?: now) - (w.`in` + shiftMs(s)))
}

/** 「곧 퇴근」 알림(10분 전)을 지금 보낼지 */
fun soonDue(s: AppState, now: Long): Boolean {
    val w = s.work ?: return false
    if (w.`in` <= 0 || w.out != null || w.soon || w.told) return false
    val plan = planOut(s, w)
    return now >= plan - SOON && now < plan
}

/** 「퇴근할까요」 알림(정각)을 지금 보낼지: 출근했고, 퇴근 안 눌렀고, 예정 시각이 지났고, 아직 안 보냈고, 지난 지 3시간 안 */
fun offDue(s: AppState, now: Long): Boolean {
    val w = s.work ?: return false
    if (w.`in` <= 0 || w.out != null || w.told) return false
    val plan = planOut(s, w)
    return now >= plan && now - plan < 3 * HOUR
}

/** 야근: 예정 시각(지났으면 지금)에서 1시간 미룬다. 미룬 시각에 다시 묻는다(10분 전 알림은 다시 안 보낸다) */
fun withOvertime(s: AppState, now: Long): Work {
    val w = s.work!!
    val next = maxOf(planOut(s, w), now) + HOUR
    return w.copy(ext = next - (w.`in` + shiftMs(s)), told = false, soon = true)
}

/** 퇴근 알림(10분 전 · 정각)을 걸 시각. 알릴 게 없으면 null */
fun offAlarmAt(s: AppState, now: Long): Long? {
    val w = s.work ?: return null
    if (w.`in` <= 0 || w.out != null || w.told) return null
    val plan = planOut(s, w)
    if (now - plan >= 3 * HOUR) return null
    return if (!w.soon && now < plan - SOON) plan - SOON else plan
}

/** 「1시간 40분」 · 「35분」. 위젯 fmtDur 와 같다 */
fun fmtDur(ms: Long): String {
    val m = Math.round(ms / 60_000.0); val h = m / 60
    return if (h > 0) "${h}시간" + (if (m % 60 > 0) " ${m % 60}분" else "") else "${m}분"
}
