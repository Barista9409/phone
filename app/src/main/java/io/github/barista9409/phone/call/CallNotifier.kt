package io.github.barista9409.phone.call

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telecom.Call
import io.github.barista9409.phone.Notifications
import io.github.barista9409.phone.R

/** 着信・通話中の通知 */
object CallNotifier {
    /** 通話画面が前に出ているか（出ていれば着信のポップアップは出さない） */
    @Volatile var screenVisible = false
    private var lastQuiet: Boolean? = null

    fun update(ctx: Context) = try {
        updateInner(ctx)
    } catch (e: Exception) {
        // 通知で失敗しても通話は続ける
    }

    private fun updateInner(ctx: Context) {
        val p = CallManager.primary()
        if (p == null || p.isEnded) {
            cancel(ctx)
            return
        }
        if (p.isRinging) {
            val quiet = screenVisible
            // チャンネルを変えるときは、出ているポップアップを消すため一度取り消す
            if (lastQuiet != null && lastQuiet != quiet) cancel(ctx)
            lastQuiet = quiet
            Notifications.post(ctx, Notifications.ID_CALL, incoming(ctx, p, quiet))
        } else {
            lastQuiet = null
            Notifications.post(ctx, Notifications.ID_CALL, ongoing(ctx, p))
        }
    }

    fun cancel(ctx: Context) {
        lastQuiet = null
        Notifications.cancel(ctx, Notifications.ID_CALL)
    }

    private fun activityIntent(ctx: Context, code: Int, action: String?): PendingIntent =
        PendingIntent.getActivity(
            ctx, code,
            Intent(ctx, InCallActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (action != null) putExtra(InCallActivity.EXTRA_ACTION, action)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun broadcast(ctx: Context, code: Int, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, CallActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun subtitle(p: CallInfo): String {
        val base = if (p.name != null && p.number != null) p.number else ""
        val country = if (p.international) "海外（${p.countryName ?: "不明"}）" else ""
        return listOf(base, country).filter { it.isNotBlank() }.joinToString(" ・ ")
    }

    private fun incoming(ctx: Context, p: CallInfo, quiet: Boolean): Notification {
        val full = activityIntent(ctx, 1, null)
        val answer = activityIntent(ctx, 2, InCallActivity.ACTION_ANSWER)
        val answerRecord = activityIntent(ctx, 3, InCallActivity.ACTION_ANSWER_RECORD)
        val decline = broadcast(ctx, 4, CallActionReceiver.ACTION_DECLINE)
        val b = Notification.Builder(ctx, if (quiet) Notifications.CH_INCOMING_QUIET else Notifications.CH_INCOMING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(p.title)
            .setContentText(subtitle(p).ifBlank { "着信" })
            .setCategory(Notification.CATEGORY_CALL)
            .setFullScreenIntent(full, true)
            // 念のため：消し忘れても 2 分で消える（着信がそれより長く鳴ることはない）
            .setTimeoutAfter(2 * 60 * 1000L)
            .setContentIntent(full)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        val recordAction = Notification.Action.Builder(null, "録音して応答", answerRecord).build()
        if (Build.VERSION.SDK_INT >= 31) {
            val person = Person.Builder().setName(p.title).setImportant(true).build()
            b.setStyle(Notification.CallStyle.forIncomingCall(person, decline, answer))
            b.addAction(recordAction)
        } else {
            b.addAction(Notification.Action.Builder(null, "拒否", decline).build())
            b.addAction(recordAction)
            b.addAction(Notification.Action.Builder(null, "応答", answer).build())
        }
        return b.build()
    }

    private fun ongoing(ctx: Context, p: CallInfo): Notification {
        val open = activityIntent(ctx, 5, null)
        val hangup = broadcast(ctx, 6, CallActionReceiver.ACTION_HANGUP)
        val status = when (p.state) {
            Call.STATE_DIALING, Call.STATE_CONNECTING -> "発信中"
            Call.STATE_HOLDING -> "保留中"
            else -> "通話中"
        }
        val b = Notification.Builder(ctx, Notifications.CH_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(p.title)
            .setContentText(status)
            .setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(open)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (p.connectTime > 0) {
            b.setUsesChronometer(true).setWhen(p.connectTime)
        }
        // CallStyle の「通話中」は前景サービスでないと Android 12 以降で断られて落ちるので、普通の通知にする
        b.addAction(Notification.Action.Builder(null, "通話を終了", hangup).build())
        return b.build()
    }
}
