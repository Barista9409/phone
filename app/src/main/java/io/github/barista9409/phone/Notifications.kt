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
    const val CH_WARNING = "warning"
    const val CH_BLOCKED = "blocked"
    const val CH_UPDATE = "update"

    const val ID_WARNING = 1
    const val ID_UPDATE = 3
    private const val ID_BLOCKED_BASE = 1000

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        // 前の版（電話アプリだったころ）のチャンネルは消す
        listOf("incoming", "incoming_quiet", "ongoing", "recording").forEach { nm.deleteNotificationChannel(it) }
        nm.createNotificationChannels(
            listOf(
                // 着信音は電話アプリが鳴らすので、警告の通知は音なし（画面上部に出す）
                NotificationChannel(CH_WARNING, "知らない番号からの着信", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "電話帳にない番号から着信したときの注意（録音のすすめ）"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CH_BLOCKED, "拒否した着信", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "電話帳にない海外番号などを自動で拒否したときのお知らせ"
                },
                NotificationChannel(CH_UPDATE, "アップデート", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    /** 電話帳にない番号から着信中：注意と録音のすすめ */
    fun showUnknownCallWarning(ctx: Context, number: String?, info: NumberClassifier.Info) {
        val shown = number?.let { android.telephony.PhoneNumberUtils.formatNumber(it, io.github.barista9409.phone.data.homeRegion(ctx)) ?: it } ?: "非通知"
        val where = when {
            number == null -> "番号を出さない相手です"
            info.international -> "海外（${NumberClassifier.regionName(info.region) ?: "不明"}）の番号です"
            else -> "電話帳にない番号です"
        }
        val open = PendingIntent.getActivity(
            ctx, 11, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(ctx, CH_WARNING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("⚠ $shown から着信")
            .setContentText("$where。出るなら、通話画面の「録音」を押しましょう")
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "$where。\n・お金・キャッシュカード・暗証番号の話が出たら詐欺を疑う\n・出るなら、電話アプリの通話画面で「録音」を押す\n・あやしいと思ったらすぐ切って、家族に相談",
                ),
            )
            .setCategory(Notification.CATEGORY_STATUS)
            .setColor(0xFFB26A00.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(90_000)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        post(ctx, ID_WARNING, n)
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
