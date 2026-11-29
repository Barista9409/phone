package io.github.barista9409.phone.screening

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 調べたすべての着信の記録（通したものも、ブロックしたものも）。新しい順、最大 500 件。
 * アプリがちゃんと動いているかを確かめるためのもの。
 */
object CheckLog {
    data class Entry(
        val time: Long,
        val number: String,
        val blocked: Boolean,
        /** 理由（REASON_…） */
        val reason: String,
        val region: String?,
    )

    // ブロックした理由
    const val REASON_FOREIGN = "foreign"
    const val REASON_HIDDEN = "hidden"
    // 通した理由
    const val REASON_DOMESTIC = "domestic"
    const val REASON_CONTACT = "contact"
    const val REASON_ALLOWLIST = "allowlist"
    const val REASON_HIDDEN_OK = "hidden_ok"
    const val REASON_OFF = "off"
    const val REASON_ERROR = "error"

    fun reasonLabel(e: Entry): String = when (e.reason) {
        REASON_FOREIGN -> "海外（${NumberClassifier.regionName(e.region) ?: "不明"}）"
        REASON_HIDDEN -> "非通知"
        REASON_DOMESTIC -> "国内の番号"
        REASON_CONTACT -> "海外（${NumberClassifier.regionName(e.region) ?: "不明"}）・電話帳にある番号"
        REASON_ALLOWLIST -> "海外（${NumberClassifier.regionName(e.region) ?: "不明"}）・許可リストの番号"
        REASON_HIDDEN_OK -> "非通知（ブロックしない設定）"
        REASON_OFF -> "海外（ブロックがオフ）"
        else -> "調べられなかったため通した"
    }

    private const val MAX = 500
    private fun file(ctx: Context) = File(ctx.filesDir, "checks.json")

    @Synchronized
    fun list(ctx: Context): List<Entry> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Entry(
                    o.getLong("time"), o.getString("number"), o.getBoolean("blocked"),
                    o.getString("reason"), o.optString("region").ifBlank { null },
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** 同じ番号を 10 秒以内に記録済みなら記録しない（二重に呼ばれたとき用） */
    @Synchronized
    fun add(ctx: Context, entry: Entry) {
        val current = list(ctx)
        if (current.any { it.number == entry.number && kotlin.math.abs(it.time - entry.time) < 10_000 }) return
        val arr = JSONArray()
        (listOf(entry) + current).take(MAX).forEach {
            arr.put(
                JSONObject().put("time", it.time).put("number", it.number).put("blocked", it.blocked)
                    .put("reason", it.reason).put("region", it.region ?: ""),
            )
        }
        val tmp = File(ctx.filesDir, "checks.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file(ctx))
    }

    /** 1 件消す（同じ時刻・番号のもの） */
    @Synchronized
    fun remove(ctx: Context, time: Long, number: String) {
        save(ctx, list(ctx).filterNot { it.time == time && it.number == number })
    }

    @Synchronized
    private fun save(ctx: Context, entries: List<Entry>) {
        val arr = JSONArray()
        entries.forEach {
            arr.put(
                JSONObject().put("time", it.time).put("number", it.number).put("blocked", it.blocked)
                    .put("reason", it.reason).put("region", it.region ?: ""),
            )
        }
        val tmp = File(ctx.filesDir, "checks.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file(ctx))
    }

    @Synchronized
    fun clear(ctx: Context) {
        file(ctx).delete()
    }
}
