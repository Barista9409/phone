package io.github.barista9409.phone.call

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

/**
 * 着信音とバイブ。AndroidManifest で IN_CALL_SERVICE_RINGING=true にしているので、端末ではなくこのアプリが鳴らす。
 * - 通常モード：着信音（端末で選んだもの）＋「着信時のバイブ」がオンならバイブ
 * - マナーモード（バイブ）：バイブだけ
 * - サイレント：鳴らさない
 * - 通話中に別の着信：キャッチホンの音を 1 回
 * - おやすみモード：許可された相手（Android 13 以降で判定）以外は鳴らさない
 */
object Ringer {
    private var ringtone: Ringtone? = null
    private var vibrating = false
    private var ringingKey: String? = null
    private var silenced = false

    @Synchronized
    fun update(ctx: Context, calls: List<CallInfo>) {
        val ringing = calls.firstOrNull { it.isRinging && it.call.parent == null }
        if (ringing == null) {
            stop(ctx)
            ringingKey = null
            silenced = false
            return
        }
        if (ringing.key == ringingKey) return // もう鳴らしている（または止めた）
        stop(ctx)
        ringingKey = ringing.key
        silenced = false
        val otherActive = calls.any { it.key != ringing.key && !it.isRinging && !it.isEnded }
        if (otherActive) {
            callWaitingTone()
            return
        }
        if (!allowedByDnd(ctx, ringing)) return
        val am = ctx.getSystemService(AudioManager::class.java)
        when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> {
                playRingtone(ctx)
                if (vibrateWhenRinging(ctx)) vibrate(ctx)
            }
            AudioManager.RINGER_MODE_VIBRATE -> vibrate(ctx)
            else -> Unit
        }
    }

    /** 音量ボタンなどで着信音だけ止める */
    @Synchronized
    fun silence(ctx: Context) {
        silenced = true
        stop(ctx)
    }

    @Synchronized
    private fun stop(ctx: Context) {
        try { ringtone?.stop() } catch (_: Exception) {}
        ringtone = null
        if (vibrating) {
            try { vibrator(ctx)?.cancel() } catch (_: Exception) {}
            vibrating = false
        }
    }

    private fun playRingtone(ctx: Context) {
        try {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE)
                ?: Settings.System.DEFAULT_RINGTONE_URI
            val r = RingtoneManager.getRingtone(ctx, uri) ?: return
            r.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            r.isLooping = true
            r.play()
            ringtone = r
        } catch (_: Exception) {
        }
    }

    private fun vibrator(ctx: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)

    private fun vibrate(ctx: Context) {
        val v = vibrator(ctx) ?: return
        if (!v.hasVibrator()) return
        try {
            val effect = VibrationEffect.createWaveform(longArrayOf(0, 1000, 1000), 0)
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_RINGTONE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
            }
            vibrating = true
        } catch (_: Exception) {
        }
    }

    /** 端末の「着信時にバイブレーションもオンにする」（読めなければオン扱い） */
    private fun vibrateWhenRinging(ctx: Context): Boolean = try {
        Settings.System.getInt(ctx.contentResolver, "vibrate_when_ringing", 1) == 1
    } catch (_: Exception) {
        true
    }

    private fun allowedByDnd(ctx: Context, c: CallInfo): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL ||
            nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        ) return true
        if (Build.VERSION.SDK_INT >= 33) {
            val handle = c.call.details.handle ?: return false
            return try { nm.matchesCallFilter(handle) } catch (_: Exception) { false }
        }
        return false
    }

    private fun callWaitingTone() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80)
            tg.startTone(ToneGenerator.TONE_SUP_CALL_WAITING, 1500)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tg.release() }, 2000)
        } catch (_: Exception) {
        }
    }
}
