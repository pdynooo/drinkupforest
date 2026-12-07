package com.pdynooo.drinkupforest.wear

import android.app.Application
import androidx.wear.tiles.TileService
import com.pdynooo.drinkupforest.common.Alarms
import com.pdynooo.drinkupforest.common.Dufa
import com.pdynooo.drinkupforest.common.SyncWorker

class WearApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Alarms.openApp = WearActivity::class.java
        Alarms.channel(this)
        // 기록이 바뀌면 타일도 새로 그린다
        Dufa.onChange { ctx -> TileService.getUpdater(ctx).requestUpdate(SipTile::class.java) }
        Dufa.repo(this)
        SyncWorker.start(this)
    }
}
