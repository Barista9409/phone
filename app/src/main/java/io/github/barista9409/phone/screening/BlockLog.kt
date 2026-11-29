package io.github.barista9409.phone.screening

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 自動で拒否した着信の記録（新しい順、最大 500 件） */
object BlockLog {
    data class Entry(val time: Long, val number: String, val reason: String, val region: String?)

    private const val MAX = 500
    private fun file(ctx: Context) = File(ctx.filesDir, "blocked.json")

    @Synchronized
    fun list(ctx: Context): List<Entry> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Entry(o.getLong("time"), o.getString("number"), o.getString("reason"), o.optString("region").ifBlank { null })
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** 記録する。同じ番号を 10 秒以内に記録済みなら何もしないで false */
    @Synchronized
    fun add(ctx: Context, entry: Entry): Boolean {
        val current = list(ctx)
        if (current.any { it.number == entry.number && kotlin.math.abs(it.time - entry.time) < 10_000 }) return false
        save(ctx, (listOf(entry) + current).take(MAX))
        return true
    }

    /** 1 件消す（同じ時刻・番号のもの） */
    @Synchronized
    fun remove(ctx: Context, time: Long, number: String) {
        save(ctx, list(ctx).filterNot { it.time == time && it.number == number })
    }

    @Synchronized
    fun remove(ctx: Context, entry: Entry) {
        save(ctx, list(ctx).filterNot { it == entry })
    }

    @Synchronized
    fun clear(ctx: Context) = save(ctx, emptyList())

    private fun save(ctx: Context, entries: List<Entry>) {
        val arr = JSONArray()
        entries.forEach {
            arr.put(JSONObject().put("time", it.time).put("number", it.number).put("reason", it.reason).put("region", it.region ?: ""))
        }
        val tmp = File(ctx.filesDir, "blocked.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file(ctx))
    }
}
