package com.xenyaa.videoshot.backfill

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

private const val BACKFILL_WORK_NAME = "thumbnail_backfill"

/**
 * 縮圖回填的一次性作業（規格第十一節「執行方式」）。**一次執行只處理一批**
 * （[BackfillManager.runBatch] 補到 `videosPerRun` 支就停），
 * 還有工作沒做完的話自己重新排一個接續的 work（見 [doWork] 的 `Continued.remaining`
 * 分支）——這樣每一次執行都停在 WorkManager 給的執行時間窗口內，不會因為一支影片
 * 很多、單次執行時間過長被系統中止。
 */
class BackfillWorker(
    context: Context,
    params: WorkerParameters,
    private val runBatch: suspend () -> BackfillRunResult,
    /** 接著排下一次，`delaySec` 秒後才跑 */
    private val schedule: (context: Context, delaySec: Long) -> Unit,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        when (val result = runBatch()) {
            BackfillRunResult.Idle -> Unit
            // 被擋：停到設定裡記的時間（規格第十一節「節流」），不交給 WorkManager 的退避——那張時間表 app 管不到
            is BackfillRunResult.Paused ->
                schedule(applicationContext, maxOf(0L, result.untilSec - System.currentTimeMillis() / 1000))
            is BackfillRunResult.Continued -> if (result.remaining) schedule(applicationContext, 0L)
        }
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // 回填自己的錯（被擋已經在 runBatch 裡處理）：不重試，下次開 app 或捲到舊月份再排
        Result.failure()
    }
}

private val rescheduleBackfill: (Context, Long) -> Unit = { context, delaySec ->
    scheduleBackfill(context, replace = true, delaySec = delaySec)
}

/** 把 [BackfillManager] 接進 `BackfillWorker` 的建構子——WorkManager 自己不知道怎麼生出 `BackfillManager`。 */
class BackfillWorkerFactory(
    private val runBatch: suspend () -> BackfillRunResult,
    private val schedule: (Context, Long) -> Unit = rescheduleBackfill,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        BackfillWorker::class.java.name -> BackfillWorker(appContext, workerParameters, runBatch, schedule)
        else -> null
    }
}

/**
 * 排一次回填作業。**唯一的排程入口**——app 開機、捲到還沒補的影片、【稍後重試】、Worker 自我接續都呼叫這裡。
 * 有網路就跑，Wi-Fi 與行動網路都算（scott 2026-12-17）
 *
 * @param replace true 用 [ExistingWorkPolicy.REPLACE]（Worker 自我接續，蓋掉自己剛執行完的那一份）；
 *        false 用 [ExistingWorkPolicy.KEEP]——已經有工作在跑或在排隊（含冷卻中延後的）就不要打斷它
 * @param delaySec 冷卻中：等這麼久才跑
 */
fun scheduleBackfill(context: Context, replace: Boolean = false, delaySec: Long = 0L) {
    val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
    val request = OneTimeWorkRequestBuilder<BackfillWorker>()
        .setConstraints(constraints)
        .apply { if (delaySec > 0) setInitialDelay(delaySec, TimeUnit.SECONDS) }
        .build()
    val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
    WorkManager.getInstance(context).enqueueUniqueWork(BACKFILL_WORK_NAME, policy, request)
}
