package com.pdynooo.drinkupforest.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.time.ZoneId
import java.util.concurrent.locks.ReentrantLock

/** 기기 안 저장소. 안드로이드는 앱 전용 SharedPreferences, 시험은 메모리 */
interface KeyValue {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

/**
 * 폰 · 워치가 함께 쓰는 상태 · 동기화 엔진. 위젯 index.html 의 drink · undo · punchIn · syncNow · signIn 과 같은 흐름이다.
 * 상태 변경은 잠금 안에서 바로 끝나고, 네트워크(syncNow · finishSignIn · signOut)는 부르는 쪽이 백그라운드 스레드에서 부른다.
 */
class Repo(
    private val kv: KeyValue,
    private val http: Http = UrlHttp(),
    private val clock: () -> Long = System::currentTimeMillis,
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    companion object {
        const val K_STATE = "water-widget-v1"; const val K_AUTH = "dufa-auth"; const val K_SYNC = "dufa-sync"
    }

    @Volatile var state: AppState = load(K_STATE) ?: AppState(); private set
    @Volatile var auth: Auth? = load(K_AUTH); private set
    @Volatile var sync: SyncState = load(K_SYNC) ?: SyncState(); private set
    @Volatile var message: String = ""; private set
    private val listeners = mutableListOf<() -> Unit>()
    private val syncLock = ReentrantLock()
    // 토큰 갱신(네트워크)은 상태 잠금(this)과 따로 잠근다. 메인 스레드의 drink · undo 가 네트워크를 기다리지 않게.
    // 잠금 순서는 authLock → this 한 방향만 쓴다
    private val authLock = Any()

    private inline fun <reified T> load(k: String): T? = kv.get(k)?.let { runCatching { DufaJson.decodeFromString<T>(it) }.getOrNull() }
    private inline fun <reified T> keep(k: String, v: T?) = kv.set(k, v?.let { DufaJson.encodeToString(it) })

    fun onChange(f: () -> Unit) = synchronized(listeners) { listeners += f }
    fun removeListener(f: () -> Unit) = synchronized(listeners) { listeners -= f }
    private fun changed() = synchronized(listeners) { listeners.toList() }.forEach { it() }

    /** 서버에 올릴 것이 생겼을 때 부른다(안드로이드는 곧 맞추기를 예약한다). 동기화 결과로는 부르지 않아 되풀이되지 않는다 */
    @Volatile var onDirty: (() -> Unit)? = null
    private fun localChanged() { changed(); if (auth != null) onDirty?.invoke() }

    private fun setState(s: AppState) { state = s.copy(log = prune(s.log, clock(), zone)); keep(K_STATE, state) }
    private fun setSync(s: SyncState) { sync = s; keep(K_SYNC, s) }

    // ---------- 기록 ----------
    fun drink(ml: Int) {
        synchronized(this) {
            val now = clock(); val day = dayKey(now, zone)
            val e = Drink(uuid(), ml, now)
            setState(state.copy(log = state.log + (day to state.log[day].orEmpty() + e), last = now, warned = 0))
            markPut(day, e)
        }
        localChanged()
    }

    fun undo() {
        synchronized(this) {
            val day = dayKey(clock(), zone); val l = state.log[day].orEmpty()
            if (l.isEmpty()) return
            val gone = l.last(); val rest = l.dropLast(1)
            setState(state.copy(log = state.log + (day to rest), last = rest.lastOrNull()?.t ?: 0))
            markDel(day, gone)
        }
        localChanged()
    }

    fun resetToday() {
        synchronized(this) {
            val now = clock(); val day = dayKey(now, zone)
            state.log[day].orEmpty().forEach { markDel(day, it) }
            setState(state.copy(log = state.log + (day to emptyList()), last = now, warned = 0))
        }
        localChanged()
    }

    fun punchIn() { synchronized(this) { setState(state.copy(work = Work(clock(), false), warned = 0)); markSettings() }; localChanged() }
    fun punchCancel() { synchronized(this) { setState(state.copy(work = null, warned = 0)); markSettings() }; localChanged() }

    /** 퇴근 알림을 보냈다고 표시한다. 다른 기기가 또 알리지 않게 서버에도 올린다 */
    /** 퇴근: 지금 시각으로 남긴다. 그 뒤로 그날 퇴근 · 물 알림은 없다 */
    fun punchOut() { synchronized(this) { val w = state.work ?: return; if (w.out != null) return; setState(state.copy(work = w.copy(out = clock()))); markSettings() }; localChanged() }
    /** 퇴근 취소: 다시 근무 중으로. 이미 지난 퇴근 알림은 다시 보내지 않는다 */
    fun unpunchOut() { synchronized(this) { val w = state.work ?: return; if (w.out == null) return; setState(state.copy(work = w.copy(out = null, told = true, soon = true))); markSettings() }; localChanged() }
    /** 야근: 퇴근 알림을 1시간 미룬다 */
    fun overtime() { synchronized(this) { val w = state.work ?: return; if (w.out != null) return; setState(state.copy(work = withOvertime(state, clock()))); markSettings() }; localChanged() }
    /** 10분 전 알림을 보냈다고 남긴다(다른 기기가 또 알리지 않게) */
    fun markSoon() { synchronized(this) { val w = state.work ?: return; setState(state.copy(work = w.copy(soon = true))); markSettings() }; localChanged() }
    fun markTold() { synchronized(this) { val w = state.work ?: return; setState(state.copy(work = w.copy(told = true))); markSettings() }; localChanged() }
    fun setWarned(level: Int) { synchronized(this) { setState(state.copy(warned = level)) }; changed() }

    fun updateSettings(f: (AppState) -> AppState) {
        synchronized(this) {
            val n = f(state)
            // 범위 밖 값은 받지 않는다(서버로 가는 값과 같은 규칙)
            // 설정이 바뀌면 물 알림 단계를 처음부터 센다(위젯 bind · sGoal 과 같다)
            setState(applySettings(state, pickSettings(n)).copy(warned = 0))
            markSettings()
        }
        localChanged()
    }

    private fun markPut(day: String, e: Drink) { if (auth != null) setSync(sync.copy(pending = sync.pending + (e.id to toRow(day, e)))) }
    private fun markDel(day: String, e: Drink) { if (auth != null) setSync(sync.copy(pending = sync.pending + (e.id to toRow(day, e, true)))) }
    private fun markSettings() { if (auth != null) setSync(sync.copy(settingsDirty = true)) }

    // ---------- 서버 ----------
    private val json get() = mapOf("apikey" to Supa.KEY, "Content-Type" to "application/json")

    private fun token(grant: String, body: JsonObject): JsonObject {
        val r = http.send("POST", "${Supa.URL}/auth/v1/token?grant_type=$grant", json, body.toString())
        val j = runCatching { DufaJson.parseToJsonElement(r.body).jsonObject }.getOrDefault(JsonObject(emptyMap()))
        if (r.status !in 200..299) {
            val m = listOf("error_description", "msg", "error").firstNotNullOfOrNull { j[it]?.jsonPrimitive?.contentOrNull }
            throw HttpError(r.status, m ?: "로그인 오류 ${r.status}")
        }
        return j
    }

    private fun keepSession(j: JsonObject) {
        val user = j["user"] as? JsonObject
        val a = Auth(
            access = j.getValue("access_token").jsonPrimitive.content,
            refresh = j.getValue("refresh_token").jsonPrimitive.content,
            exp = clock() + (j["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600) * 1000,
            email = user?.get("email")?.jsonPrimitive?.contentOrNull ?: auth?.email.orEmpty(),
            uid = user?.get("id")?.jsonPrimitive?.contentOrNull ?: auth?.uid.orEmpty(),
        )
        auth = a; keep(K_AUTH, a)
    }

    /** access 토큰. 끝나기 1분 전이면 refresh 로 바꾼다. refresh 가 4xx 로 거절되면 로그아웃한다(기기 기록은 남김) */
    fun accessToken(): String = synchronized(authLock) {
        val a = auth ?: throw HttpError(401, "로그인이 필요해요")
        if (clock() > a.exp - 60_000) {
            try { keepSession(token("refresh_token", buildJsonObject { put("refresh_token", a.refresh) })) }
            catch (e: HttpError) { if (e.status in 400..499) synchronized(this) { signedOut("다시 로그인해 주세요") }; throw e }
        }
        auth?.access ?: throw HttpError(401, "로그인이 필요해요")
    }

    private fun api(method: String, path: String, body: String? = null, prefer: String? = null): JsonElement? {
        val h = json + ("Authorization" to "Bearer ${accessToken()}") + (if (prefer != null) mapOf("Prefer" to prefer) else emptyMap())
        val r = http.send(method, "${Supa.URL}/rest/v1/$path", h, body)
        if (r.status !in 200..299) throw HttpError(r.status, "서버 오류 ${r.status}")
        return if (r.body.isBlank()) null else DufaJson.parseToJsonElement(r.body)
    }

    /**
     * 올리기(안 올린 기록 · 설정) → 받기(최근 8일 중 바뀐 것 · 설정). 같은 기록을 두 번 주고받아도 결과가 같다.
     * 이미 돌고 있으면 기다리지 않고 false. 네트워크라 메인 스레드에서 부르지 않는다
     */
    fun syncNow(): Boolean {
        if (auth == null || !syncLock.tryLock()) return false
        val me = auth?.uid.orEmpty()
        try {
            val rows = sync.pending.values.toList()
            if (rows.isNotEmpty()) {
                api("POST", "drinks?on_conflict=id", DufaJson.encodeToString(ListSerializer(Row.serializer()), rows), "resolution=merge-duplicates,return=minimal")
                synchronized(this) {
                    setSync(sync.copy(pending = sync.pending.filter { (id, r) -> rows.none { it.id == id && it == r } }))
                    // 올린 기록은 이 계정 것으로 표시한다(받기 전에 로그아웃해도 섞이지 않게)
                    val sent = rows.map { it.id }.toSet()
                    setState(state.copy(log = state.log.mapValues { (_, l) -> l.map { if (it.id in sent) it.copy(u = me) else it } }))
                }
            }
            if (sync.settingsDirty) {
                synchronized(this) { setSync(sync.copy(settingsDirty = false)) }
                try {
                    val body = buildJsonObject { put("data", pickSettings(state)); put("work", workJson(state.work) ?: kotlinx.serialization.json.JsonNull) }
                    val row = api("POST", "settings?on_conflict=user_id", body.toString(), "resolution=merge-duplicates,return=representation")!!.jsonArray[0].jsonObject
                    synchronized(this) { setSync(sync.copy(settingsAt = row["updated_at"]?.jsonPrimitive?.contentOrNull)) }
                } catch (e: Exception) { synchronized(this) { setSync(sync.copy(settingsDirty = true)) }; throw e }
            }
            val from = dayKey(clock() - 7 * DAY, zone)
            val since = sync.since?.let { "&updated_at=gt." + URLEncoder.encode(isoOf(isoMs(it) - 10_000), "UTF-8") } ?: ""
            val got = DufaJson.decodeFromJsonElement(ListSerializer(Row.serializer()),
                api("GET", "drinks?select=id,day,t,ml,deleted,updated_at&day=gte.$from$since&order=updated_at.asc&limit=5000")!!)
            synchronized(this) {
                if (got.isNotEmpty()) {
                    val log = mergeRows(state.log, got, sync.pending, me)
                    val l = log[dayKey(clock(), zone)].orEmpty()
                    setState(state.copy(log = log, last = maxOf(state.last, l.lastOrNull()?.t ?: 0)))
                    setSync(sync.copy(since = got.last().updated_at))
                }
            }
            val st = api("GET", "settings?select=data,work,updated_at")!!.jsonArray.firstOrNull()?.jsonObject
            synchronized(this) {
                val at = st?.get("updated_at")?.jsonPrimitive?.contentOrNull
                if (st != null && at != null && !sync.settingsDirty && (sync.settingsAt == null || isoMs(at) > isoMs(sync.settingsAt!!))) {
                    setState(applySettings(state, st["data"]).copy(work = validWork(st["work"])))
                    setSync(sync.copy(settingsAt = at))
                }
                setSync(sync.copy(at = clock(), err = ""))
            }
            return true
        } catch (e: Exception) {
            if (auth != null) synchronized(this) { setSync(sync.copy(err = e.message ?: "맞추지 못했어요")) }
            return false
        } finally {
            syncLock.unlock(); changed()
        }
    }

    // ---------- 로그인 ----------
    /** 브라우저로 열 로그인 주소와, 돌아왔을 때 쓸 verifier */
    fun signInUrl(redirect: String = Supa.REDIRECT): Pair<String, String> {
        val v = Pkce.verifier()
        val url = "${Supa.URL}/auth/v1/authorize?provider=google&redirect_to=${URLEncoder.encode(redirect, "UTF-8")}" +
            "&code_challenge=${Pkce.challenge(v)}&code_challenge_method=s256"
        return url to v
    }

    /** 돌아온 주소로 로그인을 마친다. 실패하면 사용자에게 보일 문구, 성공하면 null */
    fun finishSignIn(callback: String, verifier: String): String? {
        try {
            val cb = parseCallback(callback)
            // 오류 문구는 주소에 실려 오므로(다른 앱이 지어 보낼 수 있다) 그대로 보여 주지 않는다
            val code = cb.code ?: return "로그인이 취소됐어요".also { say(it) }
            val j = token("pkce", buildJsonObject { put("auth_code", code); put("code_verifier", verifier) })
            synchronized(authLock) { keepSession(j) }
        } catch (e: Exception) { return (e.message ?: "로그인하지 못했어요").also { say(it) } }
        adopt()
        return null
    }

    /** 다른 방법(워치 연결 코드)으로 받은 세션을 쓴다. 응답 JSON 은 /auth/v1/token 과 같은 모양 */
    fun adoptSession(tokenResponse: JsonObject) { synchronized(authLock) { keepSession(tokenResponse) }; adopt() }

    // 이 기기 기록(최근 8일)을 계정에 올리고, 계정 기록 · 설정을 받는다. 계정에 설정이 없으면 이 기기 설정을 올린다
    private fun adopt() {
        synchronized(this) {
            val own = forAccount(state.log, auth!!.uid)
            setState(state.copy(log = own.log))
            setSync(SyncState(pending = own.mine.associate { (k, e) -> e.id to toRow(k, e) }))
            message = ""
        }
        changed()
        syncNow()
        synchronized(this) { if (auth != null && sync.settingsAt == null) setSync(sync.copy(settingsDirty = true)) }
        if (sync.settingsDirty) syncNow()
    }

    private fun say(m: String) { message = m; changed() }

    private fun signedOut(msg: String) {
        auth = null; keep<Auth>(K_AUTH, null); setSync(SyncState()); kv.set(K_SYNC, null); message = msg
    }

    /** 이 기기 로그인만 끊는다(scope=local). 서버 쪽 refresh 토큰도 폐기되게 먼저 바꾼 토큰으로 요청한다 */
    fun signOut() {
        val tok = runCatching { accessToken() }.getOrNull()
        synchronized(this) { signedOut("로그아웃했어요. 이 기기 기록은 그대로 있어요") }
        changed()
        if (tok != null) runCatching { http.send("POST", "${Supa.URL}/auth/v1/logout?scope=local", mapOf("apikey" to Supa.KEY, "Authorization" to "Bearer $tok"), null) }
    }

    /** Edge Function 호출(워치 연결 코드). 로그인했으면 토큰을 붙인다 */
    fun function(name: String, body: JsonObject, signed: Boolean): JsonObject {
        val h = json + ("Authorization" to "Bearer ${if (signed) accessToken() else Supa.KEY}")
        val r = http.send("POST", "${Supa.URL}/functions/v1/$name", h, body.toString())
        val j = runCatching { DufaJson.parseToJsonElement(r.body).jsonObject }.getOrDefault(JsonObject(emptyMap()))
        if (r.status !in 200..299) throw HttpError(r.status, j["error"]?.jsonPrimitive?.contentOrNull ?: "서버 오류 ${r.status}")
        return j
    }
}
