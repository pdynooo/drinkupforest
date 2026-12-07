package com.pdynooo.drinkupforest.phone

import android.app.Application
import com.pdynooo.drinkupforest.common.Alarms
import com.pdynooo.drinkupforest.common.Dufa
import com.pdynooo.drinkupforest.common.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Alarms.openApp = MainActivity::class.java
        Alarms.channel(this)
        // 기록이 바뀌면 홈 화면 위젯도 새로 그린다
        Dufa.onChange { ctx -> CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { ForestWidget.refresh(ctx) } }
        Dufa.repo(this)
        SyncWorker.start(this)
    }
}
