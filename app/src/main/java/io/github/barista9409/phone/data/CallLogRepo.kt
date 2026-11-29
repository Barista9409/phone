package io.github.barista9409.phone.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog

data class CallLogEntry(
    val id: Long,
    val number: String,
    val name: String?,
    val type: Int,
    val date: Long,
    val duration: Long,
    /** 続けて同じ番号とやりとりした回数 */
    val count: Int = 1,
)

object CallLogRepo {
    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    fun load(ctx: Context, limit: Int = 500): List<CallLogEntry> {
        if (!hasPermission(ctx)) return emptyList()
        val proj = arrayOf(
            CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION,
        )
        val raw = mutableListOf<CallLogEntry>()
        try {
            ctx.contentResolver.query(CallLog.Calls.CONTENT_URI, proj, null, null, CallLog.Calls.DATE + " DESC")?.use { c ->
                while (c.moveToNext() && raw.size < limit) {
                    raw += CallLogEntry(
                        c.getLong(0), c.getString(1) ?: "", c.getString(2)?.takeIf { it.isNotBlank() },
                        c.getInt(3), c.getLong(4), c.getLong(5),
                    )
                }
            }
        } catch (e: Exception) {
            return emptyList()
        }
        // 続けて同じ番号・同じ種類のものは 1 行にまとめる
        val out = mutableListOf<CallLogEntry>()
        for (e in raw) {
            val last = out.lastOrNull()
            if (last != null && last.number == e.number && last.type == e.type) {
                out[out.lastIndex] = last.copy(count = last.count + 1)
            } else {
                out += e
            }
        }
        return out
    }

    fun deleteNumber(ctx: Context, number: String) {
        try {
            ctx.contentResolver.delete(CallLog.Calls.CONTENT_URI, CallLog.Calls.NUMBER + "=?", arrayOf(number))
        } catch (_: Exception) {
        }
    }
}
