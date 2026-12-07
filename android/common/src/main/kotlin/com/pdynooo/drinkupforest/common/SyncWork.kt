package com.pdynooo.drinkupforest.common

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** 앱을 안 열어도 15분마다 다른 기기 기록을 받는다(안드로이드가 허락하는 가장 짧은 주기) */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repo = Dufa.repo(applicationContext)
        if (repo.auth != null) repo.syncNow()
        // 로그아웃 상태로 밤을 넘겨도 다음 날 첫 물 알람이 걸리게 한다
        Alarms.schedule(applicationContext)
        Result.success()
    }

    companion object {
        /** 곧 한 번 맞춘다(네트워크가 있을 때). 알림 · 타일처럼 바로 답해야 하는 곳에서 쓴다 */
        fun soon(context: Context) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniqueWork("dufa-sync-now", ExistingWorkPolicy.REPLACE, req)
        }

        fun start(context: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("dufa-sync", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
