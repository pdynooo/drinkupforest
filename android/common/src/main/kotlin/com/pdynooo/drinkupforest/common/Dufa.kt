package com.pdynooo.drinkupforest.common

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.pdynooo.drinkupforest.core.KeyValue
import com.pdynooo.drinkupforest.core.Repo

/** 앱 전용 저장소(다른 앱이 못 읽는다). 로그인 토큰도 여기 있으므로 매니페스트에서 백업을 끈다 */
class PrefsKV(context: Context) : KeyValue {
    private val p: SharedPreferences = context.getSharedPreferences("dufa", Context.MODE_PRIVATE)
    override fun get(key: String): String? = p.getString(key, null)
    // commit: 알람 · 타일처럼 곧 끝나는 프로세스에서도 저장이 남게 바로 쓴다
    override fun set(key: String, value: String?) { p.edit().apply { if (value == null) remove(key) else putString(key, value) }.commit() }
}

/** 프로세스마다 하나인 상태 엔진. 상태가 바뀌면 알람을 다시 건다 */
object Dufa {
    @Volatile private var repo: Repo? = null
    private val listeners = mutableListOf<(Context) -> Unit>()

    fun repo(context: Context): Repo = repo ?: synchronized(this) {
        repo ?: Repo(PrefsKV(context.applicationContext)).also { r ->
            repo = r
            val app = context.applicationContext
            r.onChange { Alarms.schedule(app); synchronized(listeners) { listeners.toList() }.forEach { it(app) } }
            // 마시기 · 출근 · 설정 등 기기에서 바꾼 것은 곧 서버에 올린다(화면 · 위젯 · 타일 · 알람 어디서 바꿔도)
            r.onDirty = { SyncWorker.soon(app) }
            Alarms.schedule(app)
        }
    }

    /** 상태가 바뀔 때 부를 것(홈 화면 위젯 · 타일 새로 그리기). 앱마다 Application 에서 한 번 건다 */
    fun onChange(f: (Context) -> Unit) = synchronized(listeners) { listeners += f }

    private val frames = object : android.util.LruCache<String, Bitmap>(4) {}
    /** 숲 그림(widget/frames). 없으면 null */
    fun frame(context: Context, name: String): Bitmap? = frames.get(name) ?: runCatching {
        context.assets.open("frames/$name.webp").use { BitmapFactory.decodeStream(it) }
    }.getOrNull()?.also { frames.put(name, it) }
}
