package com.pdynooo.drinkupforest.common

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pdynooo.drinkupforest.core.fmtL
import com.pdynooo.drinkupforest.core.nudgeAlarmAt
import com.pdynooo.drinkupforest.core.nudgeText
import com.pdynooo.drinkupforest.core.offAlarmAt
import com.pdynooo.drinkupforest.core.offDue
import com.pdynooo.drinkupforest.core.today
import com.pdynooo.drinkupforest.core.waterNudge

/**
 * 퇴근 · 물 알림. 상태가 바뀔 때마다 다음 알람 두 개(퇴근 · 물)를 다시 건다.
 * 정확한 시각 권한은 쓰지 않고 setAndAllowWhileIdle 로 건다(몇 분 늦을 수 있다). 설계: docs/안드로이드.md 「알림」
 */
object Alarms {
    private const val OFF = 1; private const val WATER = 2
    const val CHANNEL = "dufa"
    /** 알림을 누르면 열 화면. 앱마다 Application 에서 정한다 */
    @Volatile var openApp: Class<*>? = null

    fun schedule(context: Context) {
        val s = Dufa.repo(context).state
        val now = System.currentTimeMillis()
        set(context, OFF, offAlarmAt(s, now))
        set(context, WATER, nudgeAlarmAt(s, now))
    }

    private fun set(context: Context, kind: Int, at: Long?) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, kind, Intent(context, AlarmReceiver::class.java).putExtra("kind", kind),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (at == null) am.cancel(pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(at, System.currentTimeMillis() + 1000), pi)
    }

    /** 알람이 울렸을 때: 보낼 때가 맞는지 다시 계산해서 보낸다(다른 기기가 먼저 알렸으면 안 보낸다) */
    fun fire(context: Context) {
        val repo = Dufa.repo(context)
        val now = System.currentTimeMillis()
        val s = repo.state
        // 보냈다는 표시를 먼저 남긴다(알림에서 예외가 나도 같은 알림이 되풀이되지 않게)
        if (offDue(s, now)) {
            repo.markTold()
            runCatching { notify(context, OFF, "퇴근 시간이에요", "오늘 물 ${fmtL(today(s, now))} / ${fmtL(s.goal)}") }
            SyncWorker.soon(context)   // told 를 다른 기기에 바로 알린다
        }
        val w = repo.state
        waterNudge(w, now)?.let { level ->
            repo.setWarned(level)
            runCatching { notify(context, WATER, "물 마실 시간", nudgeText(w, now)) }
        }
        schedule(context)
    }

    fun channel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "물 · 퇴근 알림", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun notify(context: Context, id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        channel(context)
        val open = openApp?.let { PendingIntent.getActivity(context, 0, Intent(context, it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE) }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_drop).setContentTitle(title).setContentText(body)
            .setAutoCancel(true).setContentIntent(open).setCategory(NotificationCompat.CATEGORY_REMINDER).build()
        NotificationManagerCompat.from(context).notify(id, n)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val done = goAsync()
        Thread {
            try {
                // 다른 기기가 퇴근 알림을 이미 보냈는지 먼저 받아 본다. 3초 안에 못 받으면 이 기기 상태로 알린다
                // (받기는 뒤에서 계속되고, 알림을 늦추거나 goAsync 시간을 넘기지 않는다)
                val sync = Thread { runCatching { Dufa.repo(context).syncNow() } }.apply { start() }
                sync.join(3000)
                Alarms.fire(context)
            } finally { done.finish() }
        }.start()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { Alarms.schedule(context) }
}
