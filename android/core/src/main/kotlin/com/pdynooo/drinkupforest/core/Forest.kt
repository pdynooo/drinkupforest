package com.pdynooo.drinkupforest.core

import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// 숲 · 알림 계산. widget/index.html 의 dryMinutes · wilt · STAGES · message · nextAt · check 와 같은 규칙

fun total(s: AppState, day: String): Int = s.log[day].orEmpty().sumOf { it.ml }
fun today(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Int = total(s, dayKey(now, zone))

private fun clamp(v: Double, a: Double = 0.0, b: Double = 1.0) = min(b, max(a, v))
fun interval(s: AppState): Int = if (s.every > 0) s.every else 60

/** 업무 시간 안에서 마지막 한 컵 뒤로 지난 분 */
fun dryMinutes(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Double {
    val win = workWindow(s, now, zone)
    val start = max(s.last, win.from)
    val end = min(now, win.to)
    return max(0.0, (end - start) / 60000.0)
}

/** 0: 싱싱 ~ 1: 바싹 마름. 간격만큼은 봐주고, 그 뒤 간격의 3배 동안 서서히 마른다 */
fun wilt(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Double {
    if (today(s, now, zone) >= s.goal) return 0.0
    val iv = interval(s).toDouble()
    return clamp((dryMinutes(s, now, zone) - iv) / (iv * 3))
}

enum class Tone { NONE, WARN, BAD }
data class Stage(val at: Double, val text: String, val tone: Tone)

val STAGES = listOf(
    Stage(0.0, "", Tone.NONE),
    Stage(0.01, "땅이 조금 말라 가요. 한 모금 어때요?", Tone.WARN),
    Stage(0.25, "가뭄이 시작됐어요", Tone.WARN),
    Stage(0.5, "숲이 누렇게 타들어 가요", Tone.BAD),
    Stage(0.75, "땅이 갈라지고 있어요. 비가 필요해요", Tone.BAD),
    Stage(1.0, "극심한 가뭄이에요. 한 컵이면 비가 내려요", Tone.BAD),
)

fun stageOf(w: Double): Int = STAGES.indices.last { w >= STAGES[it].at }

// 컵 · 리터 글자. 위젯 cups · half · fmtC · fmtL 과 같다
fun cups(ml: Int, cup: Int): Double = (ml.toDouble() / cup * 2).roundToInt() / 2.0
fun half(n: Double): String {
    if (n == 0.5) return "½"
    val whole = n.toLong()
    return if (n - whole == 0.5) "$whole½" else whole.toString()
}
fun fmtC(ml: Int, cup: Int) = "${half(cups(ml, cup))}컵"
fun fmtL(ml: Int): String = if (ml >= 1000) {
    // 위젯 (ml / 1000).toFixed(1) 과 같게: double 값 그대로(이진 오차 포함) 반올림한다
    java.math.BigDecimal(ml / 1000.0).setScale(1, java.math.RoundingMode.HALF_UP).toPlainString().removeSuffix(".0") + "L"
} else "${ml}ml"

/** 숲 아래 한 줄 문구와 색 */
fun message(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<String, Tone> {
    val t = today(s, now, zone)
    val st = stageOf(wilt(s, now, zone))
    if (st > 0) return STAGES[st].text to STAGES[st].tone
    if (t >= s.goal) return "오늘 목표를 채웠어요. 숲이 다 자랐어요" to Tone.NONE
    if (t == 0) return "첫 컵으로 숲에 씨앗을 심어요" to Tone.NONE
    val win = workWindow(s, now, zone)
    val expect = clamp((now - win.from).toDouble() / max(HOUR, win.to - win.from))
    if (t.toDouble() / s.goal + 0.1 < expect) return "지금쯤이면 ${fmtL(((s.goal * expect) / 50).roundToInt() * 50)}였어요" to Tone.NONE
    return "${fmtC(s.goal - t, s.cup)} 남았어요" to Tone.NONE
}

/** 다음 물 알림 시각. 알림이 꺼졌거나 목표를 채웠거나 업무 시간이 끝났으면 null */
fun nextAt(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
    if (s.every <= 0 || today(s, now, zone) >= s.goal) return null
    val win = workWindow(s, now, zone)
    if (now < win.from) return win.from + interval(s) * 60000L
    val left = interval(s) - dryMinutes(s, now, zone)
    val t = now + (max(0.0, left) * 60000).toLong()
    return if (t < win.to) t else null
}

/** 지금 물 알림을 보낼 단계. 간격이 지났을 때 한 번, 그 뒤 시듦 단계가 오를 때마다 한 번. 보낼 게 없으면 null */
fun waterNudge(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Int? {
    if (s.every <= 0 || today(s, now, zone) >= s.goal) return null
    val due = dryMinutes(s, now, zone) >= interval(s)
    val level = if (due) 1 + stageOf(wilt(s, now, zone)) else 0
    return if (level > s.warned) level else null
}

fun nudgeText(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val st = stageOf(wilt(s, now, zone))
    val amount = "오늘 ${fmtL(today(s, now, zone))} / ${fmtL(s.goal)}"
    return if (st >= 2) "${STAGES[st].text.removeSuffix(".")}. $amount" else "물 한 컵 마실 시간이에요. $amount"
}

// 숲 그림: 미리 렌더링한 30장(자람 10 × 가뭄 3). 위젯 GROW · DRYS · frameSrc 와 같다
val GROW = listOf(0, 11, 22, 33, 44, 56, 67, 78, 89, 100)
val DRYS = listOf(0, 50, 100)
private fun near(list: List<Int>, x: Double) = list.minBy { abs(it - x) }
/** 그림 이름(확장자 없이) 예: f_44_50 */
fun frameName(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val r = clamp(today(s, now, zone).toDouble() / s.goal)
    val w = wilt(s, now, zone)
    return "f_${near(GROW, r * 100)}_${near(DRYS, w * 100)}"
}

/**
 * 물 알람을 걸 시각. waterNudge 가 다음에 알림을 낼 때다.
 * 간격 전이면 간격이 차는 때, 이미 알렸으면 다음 시듦 단계가 오는 때. 알릴 게 더 없거나 업무 시간이 끝나면 null.
 * (nextAt 은 화면의 「다음 한 컵」 시각이라, 지나면 「지금」이 돼 알람으로 쓰면 계속 울린다)
 */
fun nudgeAlarmAt(s: AppState, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
    if (s.every <= 0 || today(s, now, zone) >= s.goal) return null
    if (waterNudge(s, now, zone) != null) return now
    val win = workWindow(s, now, zone)
    if (now < win.from) return win.from + interval(s) * 60000L
    val iv = interval(s) * 60000.0
    // level = 1 + stage. warned 단계까지는 알렸으니 stage 가 warned 가 되는 때가 다음 알림
    val k = s.warned
    if (k >= STAGES.size) return null
    val dryNeeded = if (k == 0) iv else iv + STAGES[k].at * 3 * iv
    val start = max(s.last, win.from)
    // 시듦 단계는 1초 늦게 건다: 경계 시각 정각에는 소수 오차로 한 단계 아래로 계산될 수 있다
    val at = start + kotlin.math.ceil(dryNeeded).toLong() + (if (k == 0) 0 else 1000)
    return if (at < win.to) maxOf(at, now) else null
}
