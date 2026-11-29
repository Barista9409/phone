package io.github.barista9409.phone.ui

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.provider.BlockedNumberContract
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.barista9409.phone.BuildConfig
import io.github.barista9409.phone.MainActivity
import io.github.barista9409.phone.call.CallActions
import io.github.barista9409.phone.data.Prefs
import io.github.barista9409.phone.data.homeRegion
import io.github.barista9409.phone.recording.CallRecordAccessibilityService
import io.github.barista9409.phone.recording.RecordingStore
import io.github.barista9409.phone.screening.BlockLog
import io.github.barista9409.phone.screening.NumberClassifier
import io.github.barista9409.phone.screening.ScreeningService
import io.github.barista9409.phone.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPages(
    page: Page,
    resume: Int,
    dialer: Dialer,
    onOpen: (Page) -> Unit,
    onBack: () -> Unit,
    onCheckUpdate: () -> Unit,
    activity: MainActivity,
) {
    val title = when (page) {
        Page.SETTINGS -> "設定"
        Page.BLOCKED_LOG -> "自動で拒否した着信"
        Page.ALLOW_LIST -> "許可リスト"
        Page.BLOCKED_NUMBERS -> "ブロックした番号"
        Page.RECORDINGS -> "録音"
        Page.ABOUT -> "このアプリについて"
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(title) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            when (page) {
                Page.SETTINGS -> SettingsMain(resume, onOpen, onCheckUpdate, activity)
                Page.BLOCKED_LOG -> BlockedLogPage(dialer)
                Page.ALLOW_LIST -> AllowListPage()
                Page.BLOCKED_NUMBERS -> BlockedNumbersPage()
                Page.RECORDINGS -> RecordingsPage()
                Page.ABOUT -> AboutPage()
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchRow(title: String, desc: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (desc != null) Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LinkRow(title: String, desc: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title)
        if (desc != null) Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsMain(resume: Int, onOpen: (Page) -> Unit, onCheckUpdate: () -> Unit, activity: MainActivity) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var blockForeign by remember { mutableStateOf(prefs.blockForeignUnknown) }
    var blockHidden by remember { mutableStateOf(prefs.blockHidden) }
    var notifyBlock by remember { mutableStateOf(prefs.notifyOnBlock) }
    var speaker by remember { mutableStateOf(prefs.speakerWhileRecording) }
    var auto by remember { mutableIntStateOf(prefs.autoRecord) }
    var voiceCall by remember { mutableStateOf(prefs.recordVoiceCallSource) }
    var tones by remember { mutableStateOf(prefs.dialpadTones) }
    var autoUpdate by remember { mutableStateOf(prefs.autoUpdateCheck) }
    val isDefault by activity.isDefaultDialer
    val blockedCount by produceState(0, resume) { value = withContext(Dispatchers.IO) { BlockLog.list(ctx).size } }
    val recCount by produceState(0, resume) { value = withContext(Dispatchers.IO) { RecordingStore.list(ctx).size } }
    val a11yOn = remember(resume) { CallRecordAccessibilityService.isEnabled(ctx) }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        SectionTitle("既定の電話アプリ")
        if (isDefault) {
            LinkRow("このアプリが既定の電話アプリです", "変更は端末の設定 → アプリ → 既定のアプリ → 電話") {
                tryStart(ctx, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
        } else {
            LinkRow("既定の電話アプリにする", "着信拒否・録音・通話画面を使うのに必要です") { activity.requestDefaultDialer() }
        }

        if (android.os.Build.VERSION.SDK_INT >= 34 &&
            !ctx.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent()
        ) {
            LinkRow("⚠ 着信を全画面で表示する許可がありません", "画面が消えているときの着信が全画面になりません。タップして許可してください") {
                tryStart(ctx, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + ctx.packageName)))
            }
        }

        SectionTitle("着信拒否")
        if (isDefault && !CallActions.isScreeningApp(ctx)) {
            LinkRow("⚠ 着信の選別アプリにする", "ほかのアプリが着信の選別をしているため、自動拒否が動きません。タップして、このアプリに切り替えてください") {
                activity.requestScreeningRole()
            }
        }
        SwitchRow(
            "電話帳にない海外番号を自動で拒否",
            "自分の国（${NumberClassifier.regionName(homeRegion(ctx)) ?: homeRegion(ctx)}）以外の番号で、電話帳にも許可リストにもないもの。着信音は鳴らず、履歴に「拒否」で残ります",
            blockForeign,
        ) { blockForeign = it; prefs.blockForeignUnknown = it }
        SwitchRow("非通知の着信を拒否", "番号を出さない着信をすべて拒否します", blockHidden) { blockHidden = it; prefs.blockHidden = it }
        SwitchRow("拒否したときに通知する", "音なしの通知でお知らせします", notifyBlock) { notifyBlock = it; prefs.notifyOnBlock = it }
        LinkRow("自動で拒否した着信", "$blockedCount 件") { onOpen(Page.BLOCKED_LOG) }
        LinkRow("許可リスト", "海外の番号でも拒否しない番号") { onOpen(Page.ALLOW_LIST) }
        LinkRow("ブロックした番号", "自分でブロックした番号（端末全体のブロック一覧）") { onOpen(Page.BLOCKED_NUMBERS) }

        SectionTitle("録音")
        Text(
            "通話画面の「録音」または着信時の「録音して応答」をワンタップで録音します。相手に知らせる音やメッセージは出ません。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (a11yOn) {
            LinkRow("✓ 通話録音のユーザー補助はオンです", "通話中も相手と自分の声を録音できます")  {
                tryStart(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        } else {
            LinkRow(
                "⚠ ユーザー補助をオンにする（録音に必要）",
                "Android は通話中のマイク録音を無音にします。ユーザー補助の「あんしん電話（通話録音）」をオンにすると録音できます。" +
                    "「制限付き設定」と出てオンにできないときは、アプリ情報の右上 ⋮ →「制限付き設定を許可」を押してから、もう一度オンにしてください",
            ) {
                tryStart(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            LinkRow("アプリ情報を開く（制限付き設定の許可）") {
                tryStart(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
            }
        }
        SwitchRow(
            "録音中はスピーカーにする",
            "Android の制限で通話の音声は直接録れないため、相手の声はスピーカーから出してマイクで録ります。オフにすると自分の声だけになることがあります",
            speaker,
        ) { speaker = it; prefs.speakerWhileRecording = it }
        Text("自動で録音する", Modifier.padding(start = 16.dp, top = 8.dp))
        listOf(Prefs.AUTO_RECORD_OFF to "しない", Prefs.AUTO_RECORD_UNKNOWN to "電話帳にない番号との通話", Prefs.AUTO_RECORD_ALL to "すべての通話").forEach { (v, label) ->
            Row(
                Modifier.fillMaxWidth().clickable { auto = v; prefs.autoRecord = v }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = auto == v, onClick = { auto = v; prefs.autoRecord = v })
                Text(label)
            }
        }
        SwitchRow(
            "通話の音声を直接録る（対応機種のみ）",
            "まず通話音声そのものを試し、だめならマイクに切り替えます。多くの機種では使えません。録音が無音になるときはオフにしてください",
            voiceCall,
        ) { voiceCall = it; prefs.recordVoiceCallSource = it }
        LinkRow("録音の一覧", "$recCount 件 ・ 保存場所：内部ストレージ/${RecordingStore.folder}") { onOpen(Page.RECORDINGS) }

        SectionTitle("キーパッド")
        SwitchRow("キーパッドの音", null, tones) { tones = it; prefs.dialpadTones = it }

        SectionTitle("アップデート")
        SwitchRow("自動で確認する（1日ごと）", "新しい版があれば通知します", autoUpdate) { autoUpdate = it; prefs.autoUpdateCheck = it }
        LinkRow("今すぐ確認する", "今の版：${BuildConfig.VERSION_NAME}", onCheckUpdate)

        SectionTitle("その他")
        LinkRow("このアプリについて") { onOpen(Page.ABOUT) }
        LinkRow("通話の設定（端末）", "着信音・転送・ボイスメールなど") {
            tryStart(ctx, Intent("android.telecom.action.SHOW_CALL_SETTINGS"))
        }
        Spacer(Modifier.padding(24.dp))
    }
}

@Composable
private fun BlockedLogPage(dialer: Dialer) {
    val ctx = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val list by produceState(emptyList<BlockLog.Entry>(), reload) { value = withContext(Dispatchers.IO) { BlockLog.list(ctx) } }
    if (list.isEmpty()) {
        Text("自動で拒否した着信はありません", Modifier.padding(24.dp))
        return
    }
    TextButton(onClick = { BlockLog.clear(ctx); reload++ }, Modifier.padding(horizontal = 8.dp)) { Text("記録をすべて消す") }
    LazyColumn {
        items(list) { e ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(e.number)
                val reason = if (e.reason == ScreeningService.REASON_HIDDEN) "非通知" else "海外（${NumberClassifier.regionName(e.region) ?: "不明"}）・電話帳にない番号"
                Text("${formatWhen(e.time)} ・ $reason", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (e.reason == ScreeningService.REASON_FOREIGN) {
                    Row {
                        TextButton(onClick = {
                            val p = Prefs(ctx)
                            p.allowList = p.allowList + e.number
                            Toast.makeText(ctx, "許可リストに追加しました", Toast.LENGTH_SHORT).show()
                        }) { Text("許可リストに追加") }
                        TextButton(onClick = { dialer.call(e.number) }) { Text("かけ直す") }
                        TextButton(onClick = { BlockLog.remove(ctx, e); reload++ }) { Text("記録を消す") }
                    }
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun AllowListPage() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var list by remember { mutableStateOf(prefs.allowList.sorted()) }
    var input by remember { mutableStateOf("") }
    Column(Modifier.padding(16.dp)) {
        Text("ここにある番号は、海外の番号でも拒否しません。電話帳に登録した番号は、ここに入れなくても拒否しません。", style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("+1 202 555 0100") }, singleLine = true)
            Button(onClick = {
                val n = NumberClassifier.normalize(input, homeRegion(ctx))
                if (n.isNotBlank()) {
                    prefs.allowList = prefs.allowList + n
                    list = prefs.allowList.sorted()
                    input = ""
                }
            }, Modifier.padding(start = 8.dp)) { Text("追加") }
        }
        LazyColumn {
            items(list) { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n, Modifier.weight(1f))
                    IconButton(onClick = {
                        prefs.allowList = prefs.allowList - n
                        list = prefs.allowList.sorted()
                    }) { Icon(Icons.Filled.Delete, "削除") }
                }
            }
        }
    }
}

@Composable
private fun BlockedNumbersPage() {
    val ctx = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    val list by produceState(emptyList<Pair<Long, String>>(), reload) {
        value = withContext(Dispatchers.IO) {
            try {
                ctx.contentResolver.query(
                    BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                    arrayOf(BlockedNumberContract.BlockedNumbers.COLUMN_ID, BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER),
                    null, null, null,
                )?.use { c -> buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) } } ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
    Column(Modifier.padding(16.dp)) {
        if (!CallActions.isDefaultDialer(ctx)) Text("既定の電話アプリにすると使えます", color = MaterialTheme.colorScheme.error)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("ブロックする番号") }, singleLine = true)
            Button(onClick = { if (input.isNotBlank()) { blockNumber(ctx, input.trim()); input = ""; reload++ } }, Modifier.padding(start = 8.dp)) { Text("追加") }
        }
        LazyColumn {
            items(list) { (id, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n, Modifier.weight(1f))
                    IconButton(onClick = {
                        try {
                            ctx.contentResolver.delete(
                                Uri.withAppendedPath(BlockedNumberContract.BlockedNumbers.CONTENT_URI, id.toString()), null, null,
                            )
                        } catch (_: Exception) {
                        }
                        reload++
                    }) { Icon(Icons.Filled.Delete, "ブロックを解除") }
                }
            }
        }
    }
}

@Composable
private fun RecordingsPage() {
    val ctx = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val items by produceState(emptyList<RecordingStore.Item>(), reload) { value = withContext(Dispatchers.IO) { RecordingStore.list(ctx) } }
    var playing by remember { mutableStateOf<Uri?>(null) }
    val player = remember { mutableStateOf<MediaPlayer?>(null) }
    var confirmDelete by remember { mutableStateOf<RecordingStore.Item?>(null) }
    DisposableEffect(Unit) { onDispose { player.value?.release() } }

    fun stop() {
        player.value?.release()
        player.value = null
        playing = null
    }

    confirmDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("録音を削除しますか") },
            text = { Text(item.name) },
            confirmButton = {
                TextButton(onClick = {
                    if (playing == item.uri) stop()
                    if (!RecordingStore.delete(ctx, item)) Toast.makeText(ctx, "削除できません（ファイルアプリで消してください）", Toast.LENGTH_LONG).show()
                    confirmDelete = null
                    reload++
                }) { Text("削除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("やめる") } },
        )
    }

    Text(
        "保存場所：内部ストレージ/${RecordingStore.folder}\nファイルアプリ（「録音」や「音楽」）からも見られます。アプリを消しても残ります。",
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp),
    )
    if (items.isEmpty()) {
        Text("録音はありません", Modifier.padding(24.dp))
        return
    }
    LazyColumn {
        items(items, key = { it.uri.toString() }) { item ->
            val base = item.name.removeSuffix(".m4a")
            val parts = base.split("_")
            val date = if (parts.size >= 2 && parts[0].length == 8 && parts[1].length >= 4) {
                "${parts[0].substring(0, 4)}/${parts[0].substring(4, 6)}/${parts[0].substring(6, 8)} ${parts[1].substring(0, 2)}:${parts[1].substring(2, 4)}"
            } else formatWhen(item.date)
            val who = parts.drop(2).reversed().joinToString(" ")
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    if (playing == item.uri) {
                        stop()
                    } else {
                        stop()
                        try {
                            player.value = MediaPlayer().apply {
                                setAudioAttributes(
                                    android.media.AudioAttributes.Builder()
                                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .build(),
                                )
                                setDataSource(ctx, item.uri)
                                setOnCompletionListener { stop() }
                                prepare()
                                start()
                            }
                            playing = item.uri
                        } catch (e: Exception) {
                            Toast.makeText(ctx, "再生できません", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Icon(if (playing == item.uri) Icons.Filled.Pause else Icons.Filled.PlayArrow, "再生") }
                Column(Modifier.weight(1f)) {
                    Text(who.ifBlank { item.name })
                    Text("$date ・ ${item.size / 1024} KB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, item.uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    tryStart(ctx, Intent.createChooser(send, "録音を共有"))
                }) { Icon(Icons.Filled.Share, "共有") }
                IconButton(onClick = { confirmDelete = item }) { Icon(Icons.Filled.Delete, "削除") }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun AboutPage() {
    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("あんしん電話 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.padding(4.dp))
        Text("詐欺電話の対策をした電話アプリです。")
        Text("・電話帳にない海外番号からの着信を自動で拒否")
        Text("・着信時にワンタップで録音（相手には知らせません）")
        Text("・それ以外は普通の電話アプリと同じです")
        Spacer(Modifier.padding(8.dp))
        Text("使っている部品", style = MaterialTheme.typography.titleSmall)
        Text("libphonenumber（Apache License 2.0）、AndroidX・Jetpack Compose（Apache License 2.0）", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.padding(8.dp))
        Text("配布元：github.com/${Updater.REPO}", style = MaterialTheme.typography.bodySmall)
    }
}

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
