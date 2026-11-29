package io.github.barista9409.phone.recording

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 通話の録音。相手に知らせる音などは一切出さない。
 *
 * Android 10 以降、通話中に普通のアプリがマイクで録ると「無音」にされる。
 * ユーザー補助（CallRecordAccessibilityService）をオンにすると録れるようになる。
 * 録音はいったんアプリのキャッシュに書き、止めたら「Recordings/あんしん電話」に移す（RecordingStore）。
 */
object CallRecorder {
    data class State(
        val active: Boolean = false,
        val callKey: String? = null,
        val startedAt: Long = 0,
        val file: File? = null,
        val sourceLabel: String = "",
        /** 数秒たっても音が入っていない */
        val silent: Boolean = false,
    )

    val state = MutableStateFlow(State())
    private var recorder: MediaRecorder? = null
    private var displayName: String = ""
    private var appCtx: Context? = null
    private val handler = Handler(Looper.getMainLooper())

    private fun tmpDir(ctx: Context): File = File(ctx.cacheDir, "recording").apply { mkdirs() }

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\s]"), "").take(40)

    @Synchronized
    fun start(ctx: Context, callKey: String, number: String?, name: String?, tryVoiceCall: Boolean): Boolean {
        if (state.value.active) return true
        appCtx = ctx.applicationContext
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.JAPAN).format(Date())
        val parts = listOfNotNull(stamp, number?.let(::safe)?.ifBlank { null } ?: "非通知", name?.let(::safe)?.ifBlank { null })
        displayName = parts.joinToString("_") + ".m4a"
        val sources = buildList {
            if (tryVoiceCall) add(MediaRecorder.AudioSource.VOICE_CALL to "通話音声")
            // VOICE_RECOGNITION は加工の少ないマイク。VOICE_COMMUNICATION はエコー除去で相手の声を消すので使わない
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "マイク")
            add(MediaRecorder.AudioSource.MIC to "マイク")
        }
        return startWith(ctx, callKey, sources)
    }

    private fun startWith(ctx: Context, callKey: String, sources: List<Pair<Int, String>>): Boolean {
        for ((i, pair) in sources.withIndex()) {
            val (src, label) = pair
            val file = File(tmpDir(ctx), "rec_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            try {
                r.setAudioSource(src)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioChannels(1)
                r.setAudioSamplingRate(44100)
                r.setAudioEncodingBitRate(96_000)
                r.setOutputFile(file.absolutePath)
                r.prepare()
                r.start()
                recorder = r
                val started = if (state.value.startedAt > 0 && state.value.callKey == callKey) state.value.startedAt else System.currentTimeMillis()
                state.value = State(true, callKey, started, file, label)
                r.maxAmplitude // 最初の呼び出しは 0 を返すので空読み
                scheduleSilenceCheck(ctx, callKey, sources.drop(i + 1))
                return true
            } catch (e: Exception) {
                try { r.release() } catch (_: Exception) {}
                file.delete()
            }
        }
        return false
    }

    /** 4 秒たっても無音なら、次の方式に切り替える。最後の方式でも無音なら「無音」と知らせる */
    private fun scheduleSilenceCheck(ctx: Context, callKey: String, rest: List<Pair<Int, String>>) {
        handler.postDelayed({
            synchronized(this) {
                val r = recorder ?: return@synchronized
                if (state.value.callKey != callKey) return@synchronized
                val amp = try { r.maxAmplitude } catch (_: Exception) { 1 }
                if (amp > 0) return@synchronized
                if (rest.isNotEmpty()) {
                    discardCurrent()
                    startWith(ctx, callKey, rest)
                } else {
                    state.value = state.value.copy(silent = true)
                }
            }
        }, 4000)
    }

    private fun discardCurrent() {
        val r = recorder ?: return
        try { r.stop() } catch (_: Exception) {}
        try { r.release() } catch (_: Exception) {}
        recorder = null
        state.value.file?.delete()
    }

    @Synchronized
    fun stop() {
        handler.removeCallbacksAndMessages(null)
        val r = recorder ?: run {
            state.value = State()
            return
        }
        val f = state.value.file
        var ok = true
        try {
            r.stop()
        } catch (e: Exception) {
            ok = false // 短すぎるとき stop が失敗する
        } finally {
            try { r.release() } catch (_: Exception) {}
            recorder = null
            state.value = State()
            RecordingService.onRecorderStopped()
        }
        val ctx = appCtx
        if (f != null) {
            if (ok && ctx != null && f.length() > 0) {
                Thread { RecordingStore.save(ctx, f, displayName) }.start()
            } else {
                f.delete()
            }
        }
    }
}
