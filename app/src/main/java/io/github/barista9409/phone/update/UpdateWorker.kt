package io.github.barista9409.phone.update

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.barista9409.phone.MainActivity
import io.github.barista9409.phone.Notifications
import io.github.barista9409.phone.R
import io.github.barista9409.phone.data.Prefs
import java.util.concurrent.TimeUnit

/** 1日ごとにアップデートを確認し、新しい版があれば通知する */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!Prefs(applicationContext).autoUpdateCheck) return Result.success()
        val r = Updater.check()
        if (r is Updater.Check.Available) {
            val ctx = applicationContext
            val open = PendingIntent.getActivity(
                ctx, 30,
                Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_UPDATE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = Notification.Builder(ctx, Notifications.CH_UPDATE)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("アップデートがあります")
                .setContentText("版 ${r.release.version} を入れられます")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            Notifications.post(ctx, Notifications.ID_UPDATE, n)
        }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("update-check", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
