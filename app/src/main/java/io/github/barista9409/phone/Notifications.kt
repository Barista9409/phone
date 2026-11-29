package io.github.barista9409.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.barista9409.phone.screening.BlockLog
import io.github.barista9409.phone.screening.NumberClassifier

object Notifications {
    const val CH_BLOCKED = "blocked"
    const val CH_UPDATE = "update"

    const val ID_UPDATE = 3
    private const val ID_BLOCKED_BASE = 1000

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        // 前の版（電話アプリだったころ）のチャンネルは消す
        listOf("incoming", "incoming_quiet", "ongoing", "recording", "warning").forEach { nm.deleteNotificationChannel(it) }
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_BLOCKED, "拒否した着信", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "電話帳にない海外番号などを自動で拒否したときのお知らせ"
                },
                NotificationChannel(CH_UPDATE, "アップデート", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    fun showBlocked(ctx: Context, e: BlockLog.Entry) {
        val country = NumberClassifier.regionName(e.region)
        val text = when (e.reason) {
            "hidden" -> "非通知の着信をブロックしました"
            else -> "${e.number}${country?.let { "（$it）" } ?: ""} からの着信をブロックしました"
        }
        val open = PendingIntent.getActivity(
            ctx, 10,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_BLOCKED)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(ctx, CH_BLOCKED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (e.reason == "hidden") "非通知の着信をブロックしました" else "海外からの着信をブロックしました")
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        post(ctx, ID_BLOCKED_BASE + (e.time % 100000).toInt(), n)
    }

    fun post(ctx: Context, id: Int, n: Notification) {
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(id, n)
        } catch (e: Exception) {
            // 通知の権限がない・システムに断られた。通知が出せなくても落ちないようにする
        }
    }

    fun cancel(ctx: Context, id: Int) = ctx.getSystemService(NotificationManager::class.java).cancel(id)
}
