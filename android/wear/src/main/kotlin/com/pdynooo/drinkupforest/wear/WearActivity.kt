package com.pdynooo.drinkupforest.wear

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.pdynooo.drinkupforest.common.Dufa
import com.pdynooo.drinkupforest.core.HttpError
import com.pdynooo.drinkupforest.core.Repo
import com.pdynooo.drinkupforest.core.cups
import com.pdynooo.drinkupforest.core.fmtL
import com.pdynooo.drinkupforest.core.frameName
import com.pdynooo.drinkupforest.core.half
import com.pdynooo.drinkupforest.core.message
import com.pdynooo.drinkupforest.core.punchOf
import com.pdynooo.drinkupforest.core.SOON
import com.pdynooo.drinkupforest.core.fmtDur
import com.pdynooo.drinkupforest.core.overtimeMs
import com.pdynooo.drinkupforest.core.today
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Blue = Color(0xFF6AAEFF)
// 한국어 문구는 낱말 중간에서 끊지 않는다(안드로이드 13 이상에서 동작, 그 아래는 기본 줄바꿈)
private val KoreanBreak = LineBreak(LineBreak.Strategy.Balanced, LineBreak.Strictness.Normal, LineBreak.WordBreak.Phrase)
private val hm = SimpleDateFormat("HH:mm", Locale.KOREA)

class WearActivity : ComponentActivity() {
    private val repo by lazy { Dufa.repo(this) }
    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { MaterialTheme { WearScreen(repo, ::background) } }
    }

    override fun onResume() { super.onResume(); background { repo.syncNow() } }

    private fun background(f: () -> Unit) { lifecycleScope.launch(Dispatchers.IO) { runCatching(f) } }
}

@Composable
private fun WearScreen(repo: Repo, background: (() -> Unit) -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    var tick by remember { mutableLongStateOf(0L) }
    DisposableEffect(repo) { val f = { version++; Unit }; repo.onChange(f); onDispose { repo.removeListener(f) } }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    val now = remember(version, tick) { System.currentTimeMillis() }
    val s = remember(version, tick) { repo.state }
    val ctx = LocalContext.current
    val t = today(s, now)
    var pairing by remember { mutableStateOf(false) }
    val list = rememberScalingLazyListState()

    Scaffold(timeText = { TimeText() }) {
        ScalingLazyColumn(Modifier.fillMaxWidth(), state = list, horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                val bmp = remember(frameName(s, now)) { Dufa.frame(ctx, frameName(s, now)) }
                bmp?.let { Image(it.asImageBitmap(), "숲", Modifier.size(96.dp).clip(CircleShape), contentScale = ContentScale.Crop) }
            }
            item { Text("${half(cups(t, s.cup))}컵", fontSize = 30.sp, fontWeight = FontWeight.Bold) }
            item { Text("${fmtL(t)} / ${fmtL(s.goal)}", color = Color.LightGray, fontSize = 14.sp) }
            item { Text(message(s, now).first, fontSize = 12.sp, textAlign = TextAlign.Center, color = Color.LightGray, modifier = Modifier.padding(horizontal = 12.dp),
                style = TextStyle(lineBreak = KoreanBreak)) }
            item {
                Chip(onClick = { repo.drink(s.cup); background { repo.syncNow() } }, label = { Text("+1컵") },
                    colors = ChipDefaults.primaryChipColors(backgroundColor = Blue), modifier = Modifier.fillMaxWidth())
            }
            item {
                val p = punchOf(s, now)
                if (p == null) Chip(onClick = { repo.punchIn(); background { repo.syncNow() } }, label = { Text("출근했어요") },
                    secondaryLabel = { Text("누르면 퇴근 알림") }, colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth())
                else if (p.done) Chip(onClick = {}, label = { Text("퇴근 ${hm.format(Date(p.out))}") },
                    secondaryLabel = { Text(overtimeMs(s, now).let { if (it >= 60_000) "야근 ${fmtDur(it)}" else "${hm.format(Date(p.`in`))} 출근" }) },
                    colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth())
                else Chip(onClick = { repo.punchOut(); background { repo.syncNow() } }, label = { Text("퇴근했어요") },
                    secondaryLabel = { Text((if ((s.work?.ext ?: 0) > 0) "야근 · " else "") + "예정 ${hm.format(Date(p.plan))}") },
                    colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth())
            }
            // 10분 전부터 야근(1시간 미루기)
            if (punchOf(s, now)?.let { !it.done && now >= it.plan - SOON } == true) item {
                Chip(onClick = { repo.overtime(); background { repo.syncNow() } }, label = { Text("야근") }, secondaryLabel = { Text("1시간 뒤 다시 물어봐요") },
                    colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth())
            }
            item { Spacer8() }
            if (repo.auth == null) {
                item {
                    if (pairing) PairCode(repo) { pairing = false }
                    else Chip(onClick = { pairing = true }, label = { Text("폰과 계정 연결") }, secondaryLabel = { Text("맥 · 폰과 기록 맞추기") },
                        colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth())
                }
            } else {
                item { Text(repo.auth?.email.orEmpty(), fontSize = 11.sp, color = Color.Gray) }
                item {
                    Chip(onClick = { background { repo.signOut() } }, label = { Text("로그아웃") },
                        colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable private fun Spacer8() = androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))

/** 워치에 6자리 코드를 띄우고, 폰 앱에서 그 코드를 넣으면 이 워치가 같은 계정으로 로그인한다 */
@Composable
private fun PairCode(repo: Repo, done: () -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf("코드를 받는 중이에요") }
    var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(round) {
        withContext(Dispatchers.IO) {
            val started = runCatching { repo.function("watch-pair", buildJsonObject { put("action", "start") }, signed = false) }
                .getOrElse { msg = "인터넷 연결을 확인해 주세요"; return@withContext }
            code = started["code"]?.jsonPrimitive?.contentOrNull
            val secret = started["secret"]?.jsonPrimitive?.contentOrNull ?: return@withContext
            msg = "폰 앱 「워치 연결」에 넣어 주세요"
            val until = System.currentTimeMillis() + 5 * 60_000
            while (System.currentTimeMillis() < until) {
                delay(3000)
                val r = try { repo.function("watch-pair", buildJsonObject { put("action", "poll"); put("secret", secret) }, signed = false) }
                    catch (e: HttpError) { if (e.status == 410) break else continue } catch (e: Exception) { continue }
                if (r["access_token"] != null) { repo.adoptSession(r); withContext(Dispatchers.Main) { done() }; return@withContext }
            }
            code = null; msg = "시간이 지났어요. 눌러서 새 코드를 받아요"
        }
    }
    Chip(onClick = { if (code == null) round++ }, modifier = Modifier.fillMaxWidth(), colors = ChipDefaults.secondaryChipColors(),
        label = { Text(code?.chunked(3)?.joinToString(" ") ?: "연결 코드", fontSize = if (code != null) 22.sp else 14.sp, fontWeight = FontWeight.Bold) },
        secondaryLabel = { Text(msg, fontSize = 11.sp) })
}
