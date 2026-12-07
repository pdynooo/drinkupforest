package com.pdynooo.drinkupforest.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 마신 기록 하나. u: 이 기록을 받거나 올린 계정 id(로그아웃 중에 마신 것은 null). 위젯 S.log[day][] 와 같은 모양 */
@Serializable
data class Drink(val id: String, val ml: Int, val t: Long, val u: String? = null)

/** 출근 기록. in: 출근 버튼을 누른 시각, told: 퇴근 알림을 이미 보냈는지(어느 기기든) */
@Serializable
/** 출근 기록(#23). told: 정각 알림 보냄, soon: 10분 전 알림 보냄, ext: 야근으로 미룬 ms, out: 퇴근 누른 시각 */
data class Work(val `in`: Long, val told: Boolean = false, val soon: Boolean = false, val ext: Long = 0, val out: Long? = null)

/** 앱 상태. 위젯의 S 와 같은 이름 · 기본값을 쓴다(동기화 · 시험값을 맞추려고) */
@Serializable
data class AppState(
    val goal: Int = 2000,
    val cup: Int = 250,
    val every: Int = 60,
    val from: Int = 10,
    val to: Int = 19,
    val workH: Double = 8.0,
    val lunchH: Double = 1.0,
    val work: Work? = null,
    val log: Map<String, List<Drink>> = emptyMap(),
    val last: Long = 0,
    val warned: Int = 0,
)

/** 서버 drinks 표 한 줄. updated_at 은 받을 때만 있다(올릴 때는 빠진다) */
@Serializable
data class Row(
    val id: String,
    val day: String,
    val t: String,
    val ml: Int,
    val deleted: Boolean = false,
    val updated_at: String? = null,
)

/** 로그인 정보. exp: access 토큰이 끝나는 시각(ms) */
@Serializable
data class Auth(val access: String, val refresh: String, val exp: Long, val email: String = "", val uid: String = "")

/** 동기화 진행 상태. 위젯 dufa-sync 와 같다 */
@Serializable
data class SyncState(
    val pending: Map<String, Row> = emptyMap(),
    val since: String? = null,
    val settingsAt: String? = null,
    val settingsDirty: Boolean = false,
    val at: Long = 0,
    val err: String = "",
)

/** 저장 · 서버 주고받기에 쓰는 JSON 설정. 모르는 칸은 무시하고, null 칸은 보내지 않는다 */
val DufaJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; coerceInputValues = true }
