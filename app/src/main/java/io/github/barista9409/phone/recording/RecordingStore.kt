package io.github.barista9409.phone.recording

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * 録音の保存場所：内部ストレージの「Recordings/あんしん電話」（Android 10・11 は「Music/あんしん電話」）。
 * ファイルアプリや音楽アプリからも見える。アプリを消しても残る。
 */
object RecordingStore {
    data class Item(val uri: Uri, val name: String, val size: Long, val date: Long)

    val folder: String =
        (if (Build.VERSION.SDK_INT >= 31) Environment.DIRECTORY_RECORDINGS else Environment.DIRECTORY_MUSIC) + "/あんしん電話"

    private val collection: Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** 一時ファイルを公開の場所へ移す。成功したら一時ファイルは消す */
    fun save(ctx: Context, src: File, displayName: String): Uri? {
        val cr = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
            if (Build.VERSION.SDK_INT >= 31) put(MediaStore.Audio.Media.IS_RECORDING, 1)
        }
        return try {
            val uri = cr.insert(collection, values) ?: return null
            cr.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            src.delete()
            uri
        } catch (e: Exception) {
            null
        }
    }

    /** 前の版でアプリの中に保存した録音を移す */
    fun migrateOld(ctx: Context) {
        val dir = File(ctx.getExternalFilesDir(null) ?: return, "recordings")
        dir.listFiles { f -> f.isFile && f.name.endsWith(".m4a") }?.forEach { f ->
            if (f.length() == 0L) f.delete() else save(ctx, f, f.name)
        }
        // 途中で止まった一時ファイル
        File(ctx.cacheDir, "recording").listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 6 * 3600_000L) it.delete() }
    }

    fun list(ctx: Context): List<Item> {
        val out = mutableListOf<Item>()
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_ADDED,
        )
        try {
            ctx.contentResolver.query(
                collection, proj,
                MediaStore.Audio.Media.RELATIVE_PATH + " LIKE ?", arrayOf("$folder%"),
                MediaStore.Audio.Media.DATE_ADDED + " DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    out += Item(ContentUris.withAppendedId(collection, c.getLong(0)), c.getString(1) ?: "", c.getLong(2), c.getLong(3) * 1000)
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun delete(ctx: Context, item: Item): Boolean = try {
        ctx.contentResolver.delete(item.uri, null, null) > 0
    } catch (e: Exception) {
        false
    }
}
