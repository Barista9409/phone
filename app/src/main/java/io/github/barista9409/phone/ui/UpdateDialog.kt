package io.github.barista9409.phone.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.barista9409.phone.BuildConfig
import io.github.barista9409.phone.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** アップデートの確認とインストール */
@Composable
fun UpdateDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Updater.Check?>(null) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { result = withContext(Dispatchers.IO) { Updater.check() } }

    AlertDialog(
        onDismissRequest = { if (progress < 0) onDismiss() },
        title = { Text("アップデート") },
        text = {
            Column {
                when (val r = result) {
                    null -> Text("確認しています…")
                    is Updater.Check.UpToDate -> Text("最新の版です（${BuildConfig.VERSION_NAME}）")
                    is Updater.Check.Failed -> Text(r.message)
                    is Updater.Check.Available -> {
                        Text("新しい版 ${r.release.version} があります（今は ${BuildConfig.VERSION_NAME}）")
                        if (r.release.notes.isNotBlank()) {
                            Text(r.release.notes.take(1500), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                        }
                        if (progress >= 0) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            val r = result
            if (r is Updater.Check.Available && progress < 0) {
                TextButton(onClick = {
                    if (!ctx.packageManager.canRequestPackageInstalls()) {
                        Toast.makeText(ctx, "「この提供元のアプリを許可」をオンにして、もう一度押してください", Toast.LENGTH_LONG).show()
                        tryStart(ctx, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
                        return@TextButton
                    }
                    progress = 0f
                    error = null
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { Updater.downloadAndInstall(ctx, r.release) { progress = it } }
                        if (err != null) {
                            error = err
                            progress = -1f
                        }
                    }
                }) { Text("ダウンロードして入れる") }
            } else {
                TextButton(onClick = onDismiss) { Text("閉じる") }
            }
        },
        dismissButton = {
            if (result is Updater.Check.Available && progress < 0) TextButton(onClick = onDismiss) { Text("あとで") }
        },
    )
}
