package io.github.barista9409.phone.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import io.github.barista9409.phone.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * アプリ内アップデート。公開リポジトリ Barista9409/phone の最新 Release を見る。
 * Release には Phone.apk と Phone.apk.sha256 を置く（GitHub Actions の release.yml が作る）。
 */
object Updater {
    const val REPO = "Barista9409/phone"
    private const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    const val APK_NAME = "Phone.apk"
    /** いつも最新版の APK を指す直リンク（共有用） */
    const val LATEST_APK_URL = "https://github.com/$REPO/releases/latest/download/$APK_NAME"

    data class Release(val version: String, val notes: String, val apkUrl: String, val shaUrl: String?, val size: Long)

    sealed interface Check {
        data class Available(val release: Release) : Check
        data object UpToDate : Check
        data class Failed(val message: String) : Check
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "phone-app-updater")
            setRequestProperty("Accept", "application/vnd.github+json")
        }

    /** 通信するので、メインスレッド以外で呼ぶ */
    fun check(): Check = try {
        val conn = open(LATEST)
        when (conn.responseCode) {
            200 -> {
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val tag = json.getString("tag_name")
                val assets = json.getJSONArray("assets")
                var apk: String? = null
                var sha: String? = null
                var size = 0L
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    when (a.getString("name")) {
                        APK_NAME -> { apk = a.getString("browser_download_url"); size = a.optLong("size") }
                        "$APK_NAME.sha256" -> sha = a.getString("browser_download_url")
                    }
                }
                if (apk == null) {
                    Check.Failed("配布ファイルが見つかりません")
                } else if (Version.compare(tag, BuildConfig.VERSION_NAME) > 0) {
                    Check.Available(Release(tag.removePrefix("v"), json.optString("body"), apk, sha, size))
                } else {
                    Check.UpToDate
                }
            }
            404 -> Check.Failed("まだ配布されている版がありません（GitHub の Releases が空です）")
            else -> Check.Failed("確認できませんでした（${conn.responseCode}）")
        }
    } catch (e: Exception) {
        Check.Failed("通信できませんでした")
    }

    /** ダウンロード → SHA-256・パッケージ名・署名を確かめてインストールを始める。失敗したら理由を返す */
    fun downloadAndInstall(ctx: Context, r: Release, onProgress: (Float) -> Unit): String? {
        val file = File(ctx.cacheDir, "update.apk")
        try {
            val conn = open(r.apkUrl)
            conn.setRequestProperty("Accept", "application/octet-stream")
            if (conn.responseCode != 200) return "ダウンロードできませんでした（${conn.responseCode}）"
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.size
            val md = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        md.update(buf, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
            val actual = md.digest().joinToString("") { "%02x".format(it) }
            if (r.shaUrl != null) {
                val c = open(r.shaUrl)
                val expected = c.inputStream.bufferedReader().use { it.readText() }.trim().split(Regex("\\s+")).first().lowercase()
                if (expected != actual) return "ファイルが壊れています（SHA-256 が一致しません）"
            }
        } catch (e: Exception) {
            return "ダウンロードできませんでした"
        }
        verify(ctx, file)?.let { return it }
        return try {
            install(ctx, file)
            null
        } catch (e: Exception) {
            "インストールを始められませんでした"
        }
    }

    @Suppress("DEPRECATION")
    private fun verify(ctx: Context, apk: File): String? {
        val pm = ctx.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apk.path, flags)
        } ?: return "APK を読めません"
        if (archive.packageName != ctx.packageName) return "別のアプリの APK です"
        val installed = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageInfo(ctx.packageName, flags)
        }
        val a = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val b = installed.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        // 読めない機種ではインストーラーの署名確認に任せる
        if (a != null && b != null && a != b) return "署名が違う APK です"
        return null
    }

    private fun install(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val pi = PendingIntent.getBroadcast(
                ctx, id, Intent(ctx, InstallResultReceiver::class.java),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            s.commit(pi.intentSender)
        }
    }
}
