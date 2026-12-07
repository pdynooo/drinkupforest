package com.pdynooo.drinkupforest.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URI
import java.net.URLDecoder
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

// 동기화 순수 함수. widget/index.html 의 @sync 블록과 같은 규칙이다(시험: SyncTest)

/** 기기끼리 맞추는 설정과 허용 범위. 스킨 · 창 모드처럼 기기마다 다른 것은 맞추지 않는다 */
val SYNC_RANGE: Map<String, ClosedFloatingPointRange<Double>> = linkedMapOf(
    "goal" to 500.0..5000.0, "cup" to 50.0..1000.0, "every" to 0.0..120.0,
    "from" to 0.0..23.0, "to" to 1.0..24.0, "workH" to 1.0..16.0, "lunchH" to 0.0..3.0,
)

fun pickSettings(s: AppState): JsonObject = buildJsonObject {
    put("goal", s.goal); put("cup", s.cup); put("every", s.every); put("from", s.from); put("to", s.to)
    put("workH", num(s.workH)); put("lunchH", num(s.lunchH))
}
// 7.0 은 7 로 보낸다(위젯이 쓰는 모양과 같게)
private fun num(d: Double): Number = if (d == d.toLong().toDouble()) d.toLong() else d

/** 범위 안 숫자만 받는다. 문자열 · 범위 밖은 버린다 */
fun applySettings(s: AppState, data: JsonElement?): AppState {
    val o = data as? JsonObject ?: return s
    fun v(k: String): Double? {
        val p = o[k] as? JsonPrimitive ?: return null
        if (p.isString) return null
        val d = p.doubleOrNull ?: return null
        return if (d in SYNC_RANGE.getValue(k)) d else null
    }
    // 정수 칸에 소수가 오면 버린다(위젯은 숫자면 받지만, 이 앱 칸은 정수다)
    fun i(k: String, cur: Int) = v(k)?.takeIf { it == it.toLong().toDouble() }?.toInt() ?: cur
    return s.copy(
        goal = i("goal", s.goal), cup = i("cup", s.cup), every = i("every", s.every),
        from = i("from", s.from), to = i("to", s.to),
        workH = v("workH") ?: s.workH, lunchH = v("lunchH") ?: s.lunchH,
    )
}

fun validWork(w: JsonElement?): Work? {
    val o = w as? JsonObject ?: return null
    val p = o["in"] as? JsonPrimitive ?: return null
    if (p.isString) return null
    val t = p.doubleOrNull?.toLong() ?: return null
    if (t <= 0) return null
    val flag = { k: String -> (o[k] as? JsonPrimitive)?.let { it.content == "true" || (it.doubleOrNull ?: 0.0) != 0.0 } ?: false }
    val num = { k: String -> (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toLong() }
    // 퇴근 · 야근(#23): 야근 미룸은 0~24시간, 퇴근은 출근 뒤 시각만 받는다
    val ext = num("ext")?.takeIf { it in 1..24 * HOUR } ?: 0
    val out = num("out")?.takeIf { it > t }
    return Work(t, flag("told"), flag("soon"), ext, out)
}

fun workJson(w: Work?): JsonElement? = w?.let {
    buildJsonObject { put("in", it.`in`); put("told", it.told); put("soon", it.soon); put("ext", it.ext); put("out", it.out?.let { o -> JsonPrimitive(o) } ?: JsonNull) }
}

fun uuid(): String = UUID.randomUUID().toString()

/** 서버 시각 문자열(마이크로초까지)을 밀리초로 */
fun isoMs(s: String): Long = OffsetDateTime.parse(s).toInstant().toEpochMilli()

private val ISO_MS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
fun isoOf(t: Long): String = ISO_MS.format(Instant.ofEpochMilli(t))

fun toRow(day: String, e: Drink, deleted: Boolean = false) = Row(e.id, day, isoOf(e.t), e.ml, deleted)

/**
 * 서버 줄을 로컬 기록에 합친다. 같은 id 는 서버 것으로 바꾸고 deleted 면 뺀다.
 * 아직 안 올린 로컬 변경(pending)은 그대로 둔다. uid: 받은 계정(기록에 u 로 남긴다)
 */
fun mergeRows(log: Map<String, List<Drink>>, rows: List<Row>, pending: Map<String, Any?> = emptyMap(), uid: String? = null): Map<String, List<Drink>> {
    val out = log.mapValues { it.value.toMutableList() }.toMutableMap()
    for (r in rows) {
        if (pending.containsKey(r.id)) continue
        for (l in out.values) l.removeAll { it.id == r.id }
        if (!r.deleted && r.ml > 0) out.getOrPut(r.day) { mutableListOf() }.add(Drink(r.id, r.ml, isoMs(r.t), uid?.takeIf { it.isNotEmpty() }))
    }
    return out.mapValues { (_, l) -> l.sortedBy { it.t } }
}

data class Owned(val log: Map<String, List<Drink>>, val mine: List<Pair<String, Drink>>)

/** uid 계정으로 로그인할 때: 다른 계정 기록은 빼고, 이 계정 것과 로그아웃 중에 마신 것만 올린다 */
fun forAccount(log: Map<String, List<Drink>>, uid: String): Owned {
    val out = linkedMapOf<String, List<Drink>>()
    val mine = mutableListOf<Pair<String, Drink>>()
    for ((k, l) in log) {
        val keep = l.filter { it.u == null || it.u == uid }
        keep.forEach { mine += k to it }
        if (keep.isNotEmpty()) out[k] = keep
    }
    return Owned(out, mine)
}

/** 최근 8일(오늘 포함)만 남긴다 */
fun prune(log: Map<String, List<Drink>>, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Map<String, List<Drink>> {
    val keep = (0..7).map { dayKey(now - it * DAY, zone) }.toSet()
    return log.filterKeys { it in keep }
}

data class Callback(val code: String?, val error: String?)

/** 돌아온 주소(dufa-auth://callback?code=… 또는 #error=…)에서 code · 오류를 읽는다 */
fun parseCallback(u: String): Callback {
    val uri = URI(u)
    val q = uri.rawQuery ?: uri.rawFragment ?: ""
    val p = q.split("&").filter { it.contains("=") }.associate {
        val (k, v) = it.split("=", limit = 2)
        URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
    }
    return Callback(p["code"], p["error_description"] ?: p["error"])
}
