package io.github.barista9409.phone.recording

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import io.github.barista9409.phone.Notifications
import io.github.barista9409.phone.R
import io.github.barista9409.phone.call.InCallActivity

/** 録音中、画面を離れてもマイクを使い続けるためのサービス */
class RecordingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(
            this, 20, Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(this, Notifications.CH_RECORDING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("通話を録音中")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            startForeground(Notifications.ID_RECORDING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        val ok = CallRecorder.start(
            this,
            intent?.getStringExtra(EXTRA_KEY) ?: "",
            intent?.getStringExtra(EXTRA_NUMBER),
            intent?.getStringExtra(EXTRA_NAME),
            intent?.getBooleanExtra(EXTRA_VOICE_CALL, false) ?: false,
        )
        if (!ok) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val EXTRA_KEY = "key"
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_VOICE_CALL = "voice_call"
        @Volatile private var instance: RecordingService? = null

        /** 画面が出ているとき（ボタンを押したときなど）に呼ぶ */
        fun start(ctx: Context, key: String, number: String?, name: String?, tryVoiceCall: Boolean): Boolean = try {
            ctx.startForegroundService(
                Intent(ctx, RecordingService::class.java)
                    .putExtra(EXTRA_KEY, key).putExtra(EXTRA_NUMBER, number)
                    .putExtra(EXTRA_NAME, name).putExtra(EXTRA_VOICE_CALL, tryVoiceCall),
            )
            true
        } catch (e: Exception) {
            false
        }

        fun onRecorderStopped() {
            instance?.let {
                it.stopForeground(STOP_FOREGROUND_REMOVE)
                it.stopSelf()
            }
        }
    }
}
