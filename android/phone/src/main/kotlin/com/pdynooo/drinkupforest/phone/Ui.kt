package com.pdynooo.drinkupforest.phone

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pdynooo.drinkupforest.common.Dufa
import com.pdynooo.drinkupforest.core.AppState
import kotlin.math.roundToInt
import com.pdynooo.drinkupforest.core.SyncState
import com.pdynooo.drinkupforest.core.Auth
import com.pdynooo.drinkupforest.core.DAY
import com.pdynooo.drinkupforest.core.Repo
import com.pdynooo.drinkupforest.core.STAGES
import com.pdynooo.drinkupforest.core.Tone
import com.pdynooo.drinkupforest.core.cups
import com.pdynooo.drinkupforest.core.dayKey
import com.pdynooo.drinkupforest.core.fmtC
import com.pdynooo.drinkupforest.core.fmtL
import com.pdynooo.drinkupforest.core.frameName
import com.pdynooo.drinkupforest.core.half
import com.pdynooo.drinkupforest.core.message
import com.pdynooo.drinkupforest.core.nextAt
import com.pdynooo.drinkupforest.core.punchOf
import com.pdynooo.drinkupforest.core.SOON
import com.pdynooo.drinkupforest.core.fmtDur
import com.pdynooo.drinkupforest.core.overtimeMs
import com.pdynooo.drinkupforest.core.shiftMs
import com.pdynooo.drinkupforest.core.stageOf
import com.pdynooo.drinkupforest.core.today
import com.pdynooo.drinkupforest.core.total
import com.pdynooo.drinkupforest.core.wilt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// 위젯(widget/index.html) 화이트 · 나이트 스킨과 같은 색
private val Light = lightColorScheme(primary = Color(0xFF2F7CF6), background = Color(0xFFF5F5F3), surface = Color.White,
    onSurface = Color(0xFF17181A), onSurfaceVariant = Color(0xFF8D9095), surfaceVariant = Color(0xFFF5F5F3), outline = Color(0xFFEEEEEC), tertiary = Color(0xFF4F9A5D))
private val Dark = darkColorScheme(primary = Color(0xFF6AAEFF), background = Color(0xFF0E0F11), surface = Color(0xFF141518),
    onSurface = Color(0xFFF1F2F4), onSurfaceVariant = Color(0xFF868A92), surfaceVariant = Color(0xFF1C1E22), outline = Color(0xFF24262B), tertiary = Color(0xFF5FAE6C))
private fun toneColor(t: Tone, dark: Boolean) = when (t) {
    Tone.NONE -> Color.Unspecified
    Tone.WARN -> if (dark) Color(0xFFE6A94F) else Color(0xFFC0812A)
    Tone.BAD -> if (dark) Color(0xFFEC7D55) else Color(0xFFB2552F)
}
// 한국어 문구는 낱말 중간에서 끊지 않는다(안드로이드 13 이상)
private val KoreanBreak = androidx.compose.ui.text.style.LineBreak(androidx.compose.ui.text.style.LineBreak.Strategy.Balanced,
    androidx.compose.ui.text.style.LineBreak.Strictness.Normal, androidx.compose.ui.text.style.LineBreak.WordBreak.Phrase)
private val hm = SimpleDateFormat("HH:mm", Locale.KOREA)
private fun hm(t: Long) = hm.format(Date(t))

@Composable
fun ForestApp(repo: Repo, signIn: () -> Unit, background: (() -> Unit) -> Unit) {
    val dark = isSystemInDarkTheme()
    // 상태가 바뀌거나 30초가 지나면 다시 그린다(숲이 마르는 건 시간이 흘러서다)
    var version by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(repo) { val f = { version++; Unit }; repo.onChange(f); onDispose { repo.removeListener(f) } }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }
    // version · now 가 바뀔 때만 상태와 시각을 다시 읽는다(그리는 중에 상태를 쓰지 않는다)
    val t = remember(version, now) { System.currentTimeMillis() }
    val s = remember(version, now) { repo.state }
    // 계정 카드는 이 값들로 다시 그린다(repo 는 늘 같은 객체라 그것만 넘기면 다시 그려지지 않는다)
    val auth = remember(version) { repo.auth }; val sync = remember(version) { repo.sync }; val msg = remember(version) { repo.message }

    MaterialTheme(colorScheme = if (dark) Dark else Light,
        typography = androidx.compose.material3.Typography().let { t -> t.copy(bodyLarge = t.bodyLarge.copy(lineBreak = KoreanBreak), bodyMedium = t.bodyMedium.copy(lineBreak = KoreanBreak), labelLarge = t.labelLarge.copy(lineBreak = KoreanBreak)) }) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Forest(s, t, dark)
                Drinks(repo, s, t)
                WorkCard(repo, s, t)
                Week(s, t)
                Settings(repo, s)
                Account(repo, auth, sync, msg, signIn, background)
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun Forest(s: AppState, now: Long, dark: Boolean) {
    val ctx = LocalContext.current
    val w = wilt(s, now); val st = stageOf(w)
    val bmp = remember(frameName(s, now)) { Dufa.frame(ctx, frameName(s, now)) }
    val (msg, tone) = message(s, now)
    val r = today(s, now).toFloat() / s.goal
    Card {
        Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFF5F5F3))
            .semantics { contentDescription = if (st > 0) STAGES[st].text else if (r >= 1) "다 자란 숲" else "자라는 숲" }) {
            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Text(msg, color = toneColor(tone, dark).takeOrElse(MaterialTheme.colorScheme.onSurface), fontSize = 15.sp)
        nextAt(s, now)?.let {
            Text(if (w > 0) "지금 한 컵 마실 차례예요" else "다음 한 컵 ${hm(it)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        } ?: if (s.every <= 0) Text("알림 꺼짐", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) else Unit
    }
}
private fun Color.takeOrElse(c: Color) = if (this == Color.Unspecified) c else this

@Composable
private fun Drinks(repo: Repo, s: AppState, now: Long) {
    val t = today(s, now); val n = s.log[dayKey(now)].orEmpty().size
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(3000); sure = false } }
    Card {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(half(cups(t, s.cup)), fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Text("컵", fontSize = 18.sp, modifier = Modifier.padding(start = 2.dp, bottom = 8.dp))
            Spacer(Modifier.weight(1f))
            Text("${fmtL(t)} / ${fmtL(s.goal)} · ${(t * 100.0 / s.goal).roundToInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
        }
        LinearProgressIndicator(progress = { (t.toFloat() / s.goal).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            trackColor = MaterialTheme.colorScheme.outline, drawStopIndicator = {})
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1.0, 0.5, 2.0).forEachIndexed { i, c ->
                val ml = (c * s.cup).roundToInt()
                val label = "+${half(c)}컵"
                if (i == 0) Button({ repo.drink(ml) }, Modifier.weight(1.4f)) { Text(label) }
                else OutlinedButton({ repo.drink(ml) }, Modifier.weight(1f)) { Text(label) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (n > 0) "오늘 ${n}번" else "아직 기록이 없어요", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton({ repo.undo() }, enabled = n > 0) { Text("되돌리기") }
            // 실수로 지우지 않게 한 번 더 눌러야 지운다
            TextButton({ if (sure) { repo.resetToday(); sure = false } else sure = true }, enabled = n > 0) { Text(if (sure) "한 번 더 누르면 지워요" else "초기화") }
        }
    }
}

@Composable
private fun WorkCard(repo: Repo, s: AppState, now: Long) {
    val p = punchOf(s, now)
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(3000); sure = false } }
    Card {
        if (p == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("출근", fontWeight = FontWeight.SemiBold)
                    val h = shiftMs(s) / 3_600_000.0
                    Text("누르면 ${fmtH(h)} 뒤 퇴근 알림", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                Button({ repo.punchIn() }) { Text("출근했어요") }
            }
        } else {
            val ot = overtimeMs(s, now)
            val near = !p.done && now >= p.plan - SOON
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val head = when { p.done -> "퇴근 ${hm(p.out)}"; now >= p.plan -> "퇴근 시간이에요"; near -> "곧 퇴근 ${hm(p.plan)}"
                        (s.work?.ext ?: 0) > 0 -> "야근 · 퇴근 ${hm(p.plan)}"; else -> "퇴근 ${hm(p.plan)}" }
                    Text(head, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = if (near) MaterialTheme.colorScheme.primary else Color.Unspecified)
                    val sub = when { ot >= 60_000 -> "${hm(p.`in`)} 출근 (야근 ${fmtDur(ot)})"; else -> "${hm(p.`in`)} 출근" }
                    Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                when {
                    // 퇴근한 뒤: 잘못 눌렀으면 되돌린다
                    p.done -> TextButton({ if (sure) { repo.unpunchOut(); sure = false } else sure = true }) { Text(if (sure) "한 번 더 누르면 취소" else "퇴근 취소") }
                    // 10분 전부터: 야근 · 퇴근
                    near -> Row {
                        TextButton({ repo.overtime() }) { Text("야근") }
                        Button({ repo.punchOut() }) { Text("퇴근") }
                    }
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        if ((s.work?.ext ?: 0) == 0L) TextButton({ if (sure) { repo.punchCancel(); sure = false } else sure = true }) { Text(if (sure) "한 번 더 누르면 취소" else "출근 취소") }
                        OutlinedButton({ repo.punchOut() }) { Text("퇴근") }
                    }
                }
            }
        }
    }
}
private fun fmtH(h: Double) = if (h == h.toLong().toDouble()) "${h.toLong()}시간" else "${h}시간"

@Composable
private fun Week(s: AppState, now: Long) {
    val days = (6 downTo 0).map { now - it * DAY }
    val max = maxOf(s.goal, days.maxOf { total(s, dayKey(it)) })
    Card {
        Text("이번 주", fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().height(70.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i, d ->
                val v = total(s, dayKey(d))
                val c = Calendar.getInstance().apply { timeInMillis = d }
                Column(Modifier.weight(1f).semantics { contentDescription = fmtC(v, s.cup) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height((maxOf(6f, v * 44f / max)).dp).clip(RoundedCornerShape(4.dp))
                        .background(if (v >= s.goal) MaterialTheme.colorScheme.tertiary else if (i == 6) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline))
                    Text("일월화수목금토"[c.get(Calendar.DAY_OF_WEEK) - 1].toString(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Settings(repo: Repo, s: AppState) {
    var open by remember { mutableStateOf(false) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("설정", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton({ open = !open }) { Text(if (open) "닫기" else "열기") }
        }
        if (!open) return@Card
        Stepper("하루 목표", fmtL(s.goal)) { d -> repo.updateSettings { it.copy(goal = it.goal + d * 250) } }
        Stepper("한 컵", "${s.cup}ml") { d -> repo.updateSettings { it.copy(cup = it.cup + d * 50) } }
        Stepper("물 알림 간격", if (s.every == 0) "끔" else "${s.every}분") { d -> repo.updateSettings { it.copy(every = (it.every + d * 15).coerceAtLeast(0)) } }
        Stepper("근무 시간", fmtH(s.workH)) { d -> repo.updateSettings { it.copy(workH = it.workH + d * 0.5) } }
        Stepper("점심 시간", fmtH(s.lunchH)) { d -> repo.updateSettings { it.copy(lunchH = it.lunchH + d * 0.5) } }
        Stepper("출근 안 한 날 업무 시작", "${s.from}시") { d -> repo.updateSettings { it.copy(from = it.from + d) } }
        Stepper("출근 안 한 날 업무 끝", "${s.to}시") { d -> repo.updateSettings { it.copy(to = it.to + d) } }
    }
}

@Composable
private fun Stepper(label: String, value: String, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        TextButton({ change(-1) }, Modifier.semantics { contentDescription = "$label 줄이기" }) { Text("−", fontSize = 20.sp) }
        Text(value, modifier = Modifier.width(72.dp), fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        TextButton({ change(1) }, Modifier.semantics { contentDescription = "$label 늘리기" }) { Text("+", fontSize = 20.sp) }
    }
}

@Composable
private fun Account(repo: Repo, auth: Auth?, sync: SyncState, message: String, signIn: () -> Unit, background: (() -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var pairMsg by remember { mutableStateOf("") }
    Card {
        Text("계정 · 동기화", fontWeight = FontWeight.SemiBold)
        if (auth == null) {
            Text("구글로 로그인하면 맥 · 워치와 기록이 맞춰져요", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Button(signIn, Modifier.fillMaxWidth()) { Text("구글로 로그인") }
        } else {
            Text(auth.email, fontWeight = FontWeight.Medium)
            val st = when {
                sync.err.isNotEmpty() -> "맞추지 못했어요: ${sync.err}"
                sync.at > 0 -> "${hm(sync.at)}에 맞췄어요"
                else -> "맞추는 중이에요"
            }
            Text(st, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ background { repo.syncNow() } }) { Text("지금 맞추기") }
                TextButton({ background { repo.signOut() } }) { Text("로그아웃") }
            }
            Spacer(Modifier.height(4.dp))
            Text("워치 연결", fontWeight = FontWeight.SemiBold)
            Text("내 워치 앱에 보이는 숫자 6자리를 넣으면 워치도 이 계정으로 로그인돼요. 다른 사람이 알려 준 코드는 넣지 마세요(그 사람 워치가 내 계정에 들어와요)",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, Modifier.weight(1f), singleLine = true,
                    placeholder = { Text("123456") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                Button({
                    val c = code
                    scope.launch(Dispatchers.IO) {
                        pairMsg = runCatching { repo.function("watch-pair", buildJsonObject { put("action", "claim"); put("code", c) }, signed = true); "워치를 연결했어요. 워치에서 곧 로그인돼요" }
                            .getOrElse { it.message ?: "연결하지 못했어요" }
                        if (pairMsg.startsWith("워치를")) code = ""
                    }
                }, enabled = code.length == 6) { Text("연결") }
            }
            if (pairMsg.isNotEmpty()) Text(pairMsg, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (message.isNotEmpty()) Text(message, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
