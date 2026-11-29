package io.github.barista9409.phone.recording

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 通話の録音。相手に知らせる音などは一切出さない。
 *
 * Android 10 以降、普通のアプリは「通話の音声そのもの」を録れない（VOICE_CALL はシステム専用）。
 * そのため基本はマイクで録り、相手の声はスピーカーにして一緒に拾う。
 * 設定で「通話音声を直接」を選ぶと、まず VOICE_CALL を試し、だめならマイクに切り替える。
 */
object CallRecorder {
    data class State(
        val active: Boolean = false,
        val callKey: String? = null,
        val startedAt: Long = 0,
        val file: File? = null,
        val sourceLabel: String = "",
    )

    val state = MutableStateFlow(State())
    private var recorder: MediaRecorder? = null

    fun dir(ctx: Context): File =
        File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "recordings").apply { mkdirs() }

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\s]"), "").take(40)

    @Synchronized
    fun start(ctx: Context, callKey: String, number: String?, name: String?, tryVoiceCall: Boolean): Boolean {
        if (state.value.active) return true
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.JAPAN).format(Date())
        val parts = listOfNotNull(stamp, number?.let(::safe)?.ifBlank { null } ?: "非通知", name?.let(::safe)?.ifBlank { null })
        val file = File(dir(ctx), parts.joinToString("_") + ".m4a")
        val sources = buildList {
            if (tryVoiceCall) add(MediaRecorder.AudioSource.VOICE_CALL to "通話音声")
            // VOICE_COMMUNICATION はエコー除去でスピーカーから出る相手の声を消してしまうので使わない
            add(MediaRecorder.AudioSource.MIC to "マイク")
        }
        for ((src, label) in sources) {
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
                state.value = State(true, callKey, System.currentTimeMillis(), file, label)
                return true
            } catch (e: Exception) {
                try { r.release() } catch (_: Exception) {}
                file.delete()
            }
        }
        return false
    }

    @Synchronized
    fun stop() {
        val r = recorder ?: run {
            state.value = State()
            return
        }
        val f = state.value.file
        try {
            r.stop()
        } catch (e: Exception) {
            // 短すぎるとき stop が失敗する → 壊れたファイルは消す
            f?.delete()
        } finally {
            try { r.release() } catch (_: Exception) {}
            recorder = null
            state.value = State()
            RecordingService.onRecorderStopped()
        }
    }

    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles { f -> f.isFile && f.name.endsWith(".m4a") }?.sortedByDescending { it.lastModified() } ?: emptyList()
}
