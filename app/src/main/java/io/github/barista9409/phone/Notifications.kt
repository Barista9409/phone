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
    const val CH_INCOMING = "incoming"
    const val CH_INCOMING_QUIET = "incoming_quiet"
    const val CH_ONGOING = "ongoing"
    const val CH_BLOCKED = "blocked"
    const val CH_RECORDING = "recording"
    const val CH_UPDATE = "update"

    const val ID_CALL = 1
    const val ID_RECORDING = 2
    const val ID_UPDATE = 3
    private const val ID_BLOCKED_BASE = 1000

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                // 着信音は Telecom が鳴らすので、通知の音はなし
                NotificationChannel(CH_INCOMING, "着信", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                // 着信画面を出しているときの着信の通知（ポップアップを出さない）
                NotificationChannel(CH_INCOMING_QUIET, "着信（画面表示中）", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CH_ONGOING, "通話中", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CH_BLOCKED, "拒否した着信", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "電話帳にない海外番号などを自動で拒否したときのお知らせ"
                },
                NotificationChannel(CH_RECORDING, "録音中", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CH_UPDATE, "アップデート", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    fun showBlocked(ctx: Context, e: BlockLog.Entry) {
        val country = NumberClassifier.regionName(e.region)
        val text = when (e.reason) {
            "hidden" -> "非通知の着信を拒否しました"
            else -> "${e.number}${country?.let { "（$it）" } ?: ""} からの着信を拒否しました"
        }
        val open = PendingIntent.getActivity(
            ctx, 10,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_BLOCKED)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(ctx, CH_BLOCKED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("着信を自動で拒否しました")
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
