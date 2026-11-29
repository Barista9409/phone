package io.github.barista9409.phone.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.barista9409.phone.BuildConfig
import io.github.barista9409.phone.MainActivity
import io.github.barista9409.phone.data.Prefs
import io.github.barista9409.phone.data.homeRegion
import io.github.barista9409.phone.screening.BlockLog
import io.github.barista9409.phone.screening.CheckLog
import io.github.barista9409.phone.screening.NumberClassifier
import io.github.barista9409.phone.screening.ScreeningService
import io.github.barista9409.phone.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class Page(val title: String) { CHECKS("着信チェックの記録"), BLOCKED("ブロックした着信"), ALLOW("許可リスト"), ABOUT("このアプリについて") }

private val SafeGreen = Color(0xFF1E8E5A)
private val AlertRed = Color(0xFFC62828)

/** 見守り画面（ホーム）と、その下のページ */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuardApp(activity: MainActivity) {
    var page by remember { mutableStateOf<Page?>(null) }
    var showUpdate by remember { mutableStateOf(false) }
    val openPage by activity.openPage
    val resume by activity.resumeCount

    LaunchedEffect(openPage) {
        when (openPage) {
            MainActivity.OPEN_BLOCKED -> page = Page.BLOCKED
            MainActivity.OPEN_UPDATE -> showUpdate = true
        }
        activity.openPage.value = null
    }
    if (showUpdate) UpdateDialog(onDismiss = { showUpdate = false })
    page?.let { BackHandler { page = null } }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(page?.title ?: "着信ガード") },
            navigationIcon = {
                if (page != null) IconButton(onClick = { page = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") }
            },
        )
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (page) {
                null -> Home(activity, resume, onOpen = { page = it }, onUpdate = { showUpdate = true })
                Page.CHECKS -> ChecksPage()
                Page.BLOCKED -> BlockedPage()
                Page.ALLOW -> AllowListPage()
                Page.ABOUT -> AboutPage()
            }
        }
    }
}

// ================= ホーム =================

@Composable
private fun Home(activity: MainActivity, resume: Int, onOpen: (Page) -> Unit, onUpdate: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val screening = remember(resume) { activity.isScreeningApp() }
    val contactsOk = remember(resume) { activity.hasContactsPermission() }
    val notifOk = remember(resume) { activity.hasNotificationPermission() }
    val stillDialer = remember(resume) { activity.isStillDefaultDialer() }
    val log by produceState(emptyList<BlockLog.Entry>(), resume) { value = withContext(Dispatchers.IO) { BlockLog.list(ctx) } }
    val checks by produceState(emptyList<CheckLog.Entry>(), resume) { value = withContext(Dispatchers.IO) { CheckLog.list(ctx) } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        StatusHero(screening, prefs.blockForeignUnknown)

        // 直すべきこと
        if (!screening) {
            FixCard(
                "見守りが止まっています",
                "このアプリを「発信者番号 / 迷惑電話アプリ」に選ぶと、海外からの着信をブロックできるようになります。",
                "このアプリを選ぶ",
            ) { activity.requestScreeningRole() }
        }
        if (!contactsOk) {
            FixCard(
                "連絡先の許可がありません",
                "今は海外からの着信をすべてブロックしています（許可リストの番号は通します）。許可すると、電話帳にある海外の知り合いは通すようになります。",
                "許可する",
            ) { activity.requestMissingPermissions() }
        }
        if (!notifOk) {
            FixCard("通知の許可がありません", "知らない番号からの着信の注意が出せません。", "許可する") { activity.requestMissingPermissions() }
        }
        if (stillDialer) {
            FixCard(
                "電話アプリを標準のものに戻してください",
                "電話をかける・受ける・録音は、標準の電話アプリで行います。「既定のアプリ」→「電話アプリ」で標準の電話を選んでください。",
                "既定のアプリを開く",
            ) { tryStart(ctx, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        }

        StatsRow(log)
        RecentChecks(checks, onAll = { onOpen(Page.CHECKS) }, onBlocked = { onOpen(Page.BLOCKED) })
        ProtectionSettings(prefs)

        Text("その他", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        OtherSettings(prefs)

        Card(Modifier.fillMaxWidth()) {
            NavRow("許可リスト", "海外の番号でもブロックしない番号") { onOpen(Page.ALLOW) }
            HorizontalDivider()
            NavRow("アップデートを確認", "今の版：${BuildConfig.VERSION_NAME}", onUpdate)
            HorizontalDivider()
            UpdateSwitch(prefs)
            HorizontalDivider()
            NavRow("このアプリについて", null) { onOpen(Page.ABOUT) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatusHero(screening: Boolean, foreignOn: Boolean) {
    val ok = screening && foreignOn
    val color = if (ok) SafeGreen else AlertRed
    Card(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        colors = CardDefaults.cardColors(containerColor = color),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp).background(Color.White.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (ok) Icons.Filled.GppGood else Icons.Filled.GppMaybe, null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    if (ok) "海外からの着信をブロック中" else "ブロックしていません",
                    color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    when {
                        !screening -> "下の案内に沿って設定してください"
                        !foreignOn -> "下の「海外からの着信をブロック」をオンにしてください"
                        else -> "電話帳・許可リストにない海外番号は、鳴らさずに切ります"
                    },
                    color = Color.White.copy(alpha = 0.92f),
                )
            }
        }
    }
}

@Composable
private fun FixCard(title: String, text: String, button: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(text, color = MaterialTheme.colorScheme.onErrorContainer)
            Button(onClick = onClick, modifier = Modifier.padding(top = 8.dp)) { Text(button) }
        }
    }
}

@Composable
private fun StatsRow(log: List<BlockLog.Entry>) {
    val todayStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val weekStart = todayStart - 6 * 24 * 3600_000L
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("今日", log.count { it.time >= todayStart }, Modifier.weight(1f))
        StatTile("7日間", log.count { it.time >= weekStart }, Modifier.weight(1f))
        StatTile("これまで", log.size, Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(label: String, count: Int, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$count", fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("$label ブロック", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProtectionSettings(prefs: Prefs) {
    val ctx = LocalContext.current
    var foreign by remember { mutableStateOf(prefs.blockForeignUnknown) }
    var notify by remember { mutableStateOf(prefs.notifyOnBlock) }
    val home = remember { NumberClassifier.regionName(homeRegion(ctx)) ?: homeRegion(ctx) }
    Card(Modifier.fillMaxWidth()) {
        SwitchRow(Icons.Filled.Public, "海外からの着信をブロック", "$home 以外の番号で、電話帳にも許可リストにもないもの。鳴らさずに切り、通話履歴には残ります", foreign) {
            foreign = it; prefs.blockForeignUnknown = it
        }
        SwitchRow(Icons.Filled.Block, "ブロックしたら知らせる", "音なしの通知でお知らせします", notify) { notify = it; prefs.notifyOnBlock = it }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun OtherSettings(prefs: Prefs) {
    var hidden by remember { mutableStateOf(prefs.blockHidden) }
    var warn by remember { mutableStateOf(prefs.warnUnknown) }
    Card(Modifier.fillMaxWidth()) {
        SwitchRow(Icons.Filled.VisibilityOff, "非通知もブロック", "番号を出さない着信をすべて切ります", hidden) { hidden = it; prefs.blockHidden = it }
        SwitchRow(Icons.Filled.GppMaybe, "知らない国内番号で注意を出す", "電話帳にない番号からの着信で、画面の上に注意を出します", warn) {
            warn = it; prefs.warnUnknown = it
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun UpdateSwitch(prefs: Prefs) {
    var on by remember { mutableStateOf(prefs.autoUpdateCheck) }
    Row(
        Modifier.fillMaxWidth().clickable { on = !on; prefs.autoUpdateCheck = on }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("アップデートを自動で確認")
            Text("1日ごとに確認し、新しい版があれば通知します", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = { on = it; prefs.autoUpdateCheck = it })
    }
}

/** 最近調べた着信（通したものも）。アプリが動いているか分かるように */
@Composable
private fun RecentChecks(checks: List<CheckLog.Entry>, onAll: () -> Unit, onBlocked: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("最近の着信チェック", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (checks.isNotEmpty()) TextButton(onClick = onAll) { Text("すべて見る") }
        }
        if (checks.isEmpty()) {
            Text(
                "まだ着信がありません。着信があると、通したものもブロックしたものも、ここに記録されます。",
                Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "最後のチェック：${formatWhen(checks.first().time)}（動いています）",
                style = MaterialTheme.typography.bodySmall, color = SafeGreen,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            val recent = checks.take(5)
            val names = rememberContactNames(recent.map { it.number }, recent.firstOrNull()?.time ?: 0L)
            recent.forEach { CheckRow(it, names[it.number]) }
        }
        TextButton(onClick = onBlocked, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)) { Text("ブロックした着信だけ見る") }
    }
}

@Composable
private fun CheckRow(e: CheckLog.Entry, name: String? = null, onDelete: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val shownNumber = remember(e.number) { displayNumber(ctx, e.number) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = if (onDelete != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (e.blocked) AlertRed else SafeGreen
        Box(
            Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(if (e.blocked) "ブロック" else "通した", color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name ?: shownNumber, fontWeight = FontWeight.Medium)
            if (name != null) Text(shownNumber, style = MaterialTheme.typography.bodySmall)
            Text(
                "${formatWhen(e.time)} ・ ${CheckLog.reasonLabel(e)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "この記録を消す", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun ChecksPage() {
    val ctx = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val list by produceState(emptyList<CheckLog.Entry>(), reload) { value = withContext(Dispatchers.IO) { CheckLog.list(ctx) } }
    val names = rememberContactNames(list.map { it.number }, reload)
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("記録をすべて消しますか") },
            confirmButton = { TextButton(onClick = { CheckLog.clear(ctx); confirmClear = false; reload++ }) { Text("消す") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("やめる") } },
        )
    }
    LazyColumn {
        item {
            Text(
                "着信があるたびに、このアプリが番号を調べた結果です（新しい順、最大 500 件）。" +
                    "電話帳にある人からの着信は、Android の仕組みでこのアプリに回ってこず、記録されないことがあります。",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp),
            )
        }
        if (list.isEmpty()) {
            item { Text("まだ記録はありません", Modifier.padding(horizontal = 16.dp)) }
        }
        items(list, key = { "${it.time}_${it.number}" }) { e ->
            CheckRow(e, names[e.number], onDelete = {
                CheckLog.remove(ctx, e.time, e.number)
                // ブロックの記録（数の集計に使う）も同じものを消す
                if (e.blocked) BlockLog.remove(ctx, e.time, e.number)
                reload++
            })
            HorizontalDivider()
        }
        if (list.isNotEmpty()) {
            item { TextButton(onClick = { confirmClear = true }, Modifier.padding(8.dp)) { Text("記録をすべて消す") } }
        }
    }
}

@Suppress("unused")
@Composable
private fun RecentBlocked(log: List<BlockLog.Entry>, onAll: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("最近ブロックした着信", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (log.isNotEmpty()) TextButton(onClick = onAll) { Text("すべて見る") }
        }
        if (log.isEmpty()) {
            Text("まだありません", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            log.take(5).forEach { BlockedRow(it) }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun BlockedRow(e: BlockLog.Entry, onDelete: (() -> Unit)? = null, actions: (@Composable () -> Unit)? = null) {
    val ctx = LocalContext.current
    val shownNumber = remember(e.number) { displayNumber(ctx, e.number) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = if (onDelete != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (e.reason == ScreeningService.REASON_HIDDEN) Icons.Filled.VisibilityOff else Icons.Filled.Public,
                null, tint = AlertRed, modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(shownNumber, fontWeight = FontWeight.Medium)
                val reason = if (e.reason == ScreeningService.REASON_HIDDEN) "非通知" else "海外（${NumberClassifier.regionName(e.region) ?: "不明"}）"
                Text("${formatWhen(e.time)} ・ $reason", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "この記録を消す", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        actions?.invoke()
    }
}

@Composable
private fun NavRow(title: String, desc: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (desc != null) Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

// ================= 拒否した着信 =================

@Composable
private fun BlockedPage() {
    val ctx = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val list by produceState(emptyList<BlockLog.Entry>(), reload) { value = withContext(Dispatchers.IO) { BlockLog.list(ctx) } }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("記録をすべて消しますか") },
            confirmButton = { TextButton(onClick = { BlockLog.clear(ctx); confirmClear = false; reload++ }) { Text("消す") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("やめる") } },
        )
    }
    if (list.isEmpty()) {
        Text("ブロックした着信はありません", Modifier.padding(24.dp))
        return
    }
    LazyColumn {
        item {
            Text(
                "知り合いなのにブロックされていたら「許可リストに追加」を押すと、次から通します。",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp),
            )
        }
        items(list, key = { "${it.time}_${it.number}" }) { e ->
            BlockedRow(e, onDelete = {
                BlockLog.remove(ctx, e.time, e.number)
                CheckLog.remove(ctx, e.time, e.number)
                reload++
            }) {
                if (e.reason == ScreeningService.REASON_FOREIGN) {
                    Row(Modifier.padding(start = 22.dp)) {
                        TextButton(onClick = {
                            val p = Prefs(ctx)
                            p.allowList = p.allowList + e.number
                            Toast.makeText(ctx, "許可リストに追加しました", Toast.LENGTH_SHORT).show()
                        }) { Text("許可リストに追加") }
                        TextButton(onClick = { tryStart(ctx, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", e.number, null))) }) { Text("かけ直す") }
                    }
                }
            }
            HorizontalDivider()
        }
        item {
            TextButton(onClick = { confirmClear = true }, Modifier.padding(8.dp)) { Text("記録をすべて消す") }
        }
    }
}

// ================= 許可リスト =================

@Composable
private fun AllowListPage() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var list by remember { mutableStateOf(prefs.allowList.sorted()) }
    var input by remember { mutableStateOf("") }
    Column(Modifier.padding(16.dp)) {
        Text(
            "ここにある番号は、海外の番号でも拒否しません。電話帳に登録した番号は、ここに入れなくても拒否しません。",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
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
                HorizontalDivider()
            }
        }
    }
}

// ================= このアプリについて =================

@Composable
private fun AboutPage() {
    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("着信ガード ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text("海外からの着信（+1 など）を、鳴る前に自動でブロックするアプリです。電話をかける・受ける・録音は、いつもの電話アプリで行います。国内の着信はそのまま受けられます。")
        Spacer(Modifier.height(8.dp))
        Text("・電話帳にない海外番号からの着信を自動で拒否")
        Text("・電話帳にない番号からの着信で注意と録音のすすめ")
        Text("・非通知の拒否（オンにしたとき）")
        Spacer(Modifier.height(12.dp))
        Text("着信の番号と電話帳だけを端末の中で調べます。通話の内容や番号をどこかへ送ることはありません（アップデートの確認で GitHub に接続するだけです）。", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        Text("使っている部品", style = MaterialTheme.typography.titleSmall)
        Text("libphonenumber（Apache License 2.0）、AndroidX・Jetpack Compose（Apache License 2.0）", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Text("配布元：github.com/${Updater.REPO}", style = MaterialTheme.typography.bodySmall)
    }
}

// ================= 共通 =================

/** 表示用の番号（国内なら 070-1234-5678、海外なら +1 202-555-0100 の形） */
fun displayNumber(ctx: android.content.Context, number: String): String {
    if (!number.any { it.isDigit() }) return number
    return try {
        android.telephony.PhoneNumberUtils.formatNumber(number, homeRegion(ctx)) ?: number
    } catch (e: Exception) {
        number
    }
}

/** 番号 → 電話帳の名前（裏で調べる） */
@Composable
fun rememberContactNames(numbers: List<String>, key: Any): Map<String, String> {
    val ctx = LocalContext.current
    val names by produceState(emptyMap<String, String>(), key, numbers.size) {
        value = withContext(Dispatchers.IO) {
            numbers.distinct().filter { n -> n.any { it.isDigit() } }
                .mapNotNull { n -> io.github.barista9409.phone.data.Contacts.lookupName(ctx, n)?.let { n to it } }.toMap()
        }
    }
    return names
}

fun tryStart(ctx: android.content.Context, intent: Intent) {
    try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "開けるアプリがありません", Toast.LENGTH_SHORT).show()
    }
}

fun formatWhen(time: Long): String {
    val now = Calendar.getInstance()
    val t = Calendar.getInstance().apply { timeInMillis = time }
    val hm = SimpleDateFormat("H:mm", Locale.JAPAN).format(Date(time))
    if (now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR)) return "今日 $hm"
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR)) return "昨日 $hm"
    val sameYear = Calendar.getInstance().get(Calendar.YEAR) == t.get(Calendar.YEAR)
    return SimpleDateFormat(if (sameYear) "M/d H:mm" else "yyyy/M/d H:mm", Locale.JAPAN).format(Date(time))
}
