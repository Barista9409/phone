package io.github.barista9409.phone.ui

import android.content.Context
import android.content.Intent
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import io.github.barista9409.phone.data.Contacts
import io.github.barista9409.phone.data.Prefs
import io.github.barista9409.phone.data.homeRegion
import io.github.barista9409.phone.screening.BlockLog
import io.github.barista9409.phone.screening.CheckLog
import io.github.barista9409.phone.screening.NumberClassifier
import io.github.barista9409.phone.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class Page(val title: String) {
    SETUP("かんたん設定"), HISTORY("着信の記録"), ALLOW("許可リスト"), ABOUT("このアプリについて")
}

private val SafeGreen = Color(0xFF1E8E5A)
private val AlertRed = Color(0xFFC62828)

/** 設定の状態（画面に戻るたびに読み直す） */
private data class SetupState(
    val screening: Boolean,
    val contacts: Boolean,
    val notifications: Boolean,
    val stillDialer: Boolean,
) {
    /** おすすめの設定で、まだのものの数 */
    val recommendedMissing get() = listOf(!contacts, !notifications, stillDialer).count { it }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuardApp(activity: MainActivity) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val resume by activity.resumeCount
    val setup = remember(resume) {
        SetupState(activity.isScreeningApp(), activity.hasContactsPermission(), activity.hasNotificationPermission(), activity.isStillDefaultDialer())
    }
    // 初めて開いたとき（まだ着信を見られない状態なら）かんたん設定から始める
    var page by remember {
        mutableStateOf(
            when {
                prefs.setupDone -> null
                !activity.isScreeningApp() -> Page.SETUP
                else -> { prefs.setupDone = true; null }
            },
        )
    }
    var historyFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var showUpdate by remember { mutableStateOf(false) }
    val openPage by activity.openPage

    LaunchedEffect(openPage) {
        when (openPage) {
            MainActivity.OPEN_BLOCKED -> { historyFilter = HistoryFilter.BLOCKED; page = Page.HISTORY }
            MainActivity.OPEN_UPDATE -> showUpdate = true
        }
        activity.openPage.value = null
    }
    if (showUpdate) UpdateDialog(onDismiss = { showUpdate = false })
    page?.let { BackHandler { if (it == Page.SETUP) prefs.setupDone = true; page = null } }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(page?.title ?: "着信ガード") },
            navigationIcon = {
                if (page != null) {
                    IconButton(onClick = { if (page == Page.SETUP) prefs.setupDone = true; page = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る")
                    }
                }
            },
        )
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (page) {
                null -> Home(
                    activity, prefs, setup, resume,
                    onSetup = { page = Page.SETUP },
                    onHistory = { historyFilter = it; page = Page.HISTORY },
                    onOpen = { page = it },
                    onUpdate = { showUpdate = true },
                )
                Page.SETUP -> SetupPage(activity, setup, onDone = { prefs.setupDone = true; page = null })
                Page.HISTORY -> HistoryPage(historyFilter, onFilter = { historyFilter = it })
                Page.ALLOW -> AllowListPage()
                Page.ABOUT -> AboutPage()
            }
        }
    }
}

// ================= かんたん設定 =================

@Composable
private fun SetupPage(activity: MainActivity, s: SetupState, onDone: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("海外からの着信（+1 など）を、鳴る前にブロックできるようにします。上から順にボタンを押してください。", style = MaterialTheme.typography.bodyLarge)
        SetupStep(
            num = 1, done = s.screening, required = true,
            title = "「発信者番号 / 迷惑電話アプリ」に着信ガードを選ぶ",
            text = "着信を調べてブロックするのに必要です。出てくる画面で「着信ガード」を選び、「デフォルトに設定」を押します。",
            button = "選ぶ",
            onClick = { activity.requestScreeningRole() },
        )
        SetupStep(
            num = 2, done = s.contacts, required = false,
            title = "連絡先へのアクセスを許可する",
            text = "電話帳にある海外の知り合い（海外にいる家族など）はブロックせずに通すためです。番号はスマホの外に送りません。",
            button = "許可する",
            onClick = { activity.requestContacts() },
        )
        SetupStep(
            num = 3, done = s.notifications, required = false,
            title = "通知を許可する",
            text = "ブロックしたときのお知らせ（音なし）と、アップデートのお知らせに使います。",
            button = "許可する",
            onClick = { activity.requestNotifications() },
        )
        if (s.stillDialer) {
            SetupStep(
                num = 4, done = false, required = false,
                title = "「電話アプリ」を標準の「電話」に戻す",
                text = "前の版で着信ガードを電話アプリにしていました。開いた画面の「電話アプリ」で「電話」を選んでください。",
                button = "設定を開く",
                onClick = { activity.openDefaultApps() },
            )
        }
        Spacer(Modifier.height(4.dp))
        Button(onClick = onDone, enabled = s.screening, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (s.screening) "設定を終える" else "1 を済ませると終えられます", fontSize = 17.sp)
        }
        if (!s.screening) {
            TextButton(onClick = onDone, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("あとで設定する") }
        }
    }
}

@Composable
private fun SetupStep(num: Int, done: Boolean, required: Boolean, title: String, text: String, button: String, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (done) SafeGreen.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(32.dp).background(if (done) SafeGreen else MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Icons.Filled.Check, "済み", tint = Color.White, modifier = Modifier.size(20.dp))
                else Text("$num", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (required) "必須" else "おすすめ", style = MaterialTheme.typography.labelMedium, color = if (required) AlertRed else MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (done) {
                    Text("✓ 済みました", color = SafeGreen, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                } else {
                    Button(onClick = onClick, modifier = Modifier.padding(top = 8.dp)) { Text(button) }
                }
            }
        }
    }
}

// ================= ホーム =================

@Composable
private fun Home(
    activity: MainActivity,
    prefs: Prefs,
    setup: SetupState,
    resume: Int,
    onSetup: () -> Unit,
    onHistory: (HistoryFilter) -> Unit,
    onOpen: (Page) -> Unit,
    onUpdate: () -> Unit,
) {
    val ctx = LocalContext.current
    var foreign by remember { mutableStateOf(prefs.blockForeignUnknown) }
    var hidden by remember { mutableStateOf(prefs.blockHidden) }
    var notify by remember { mutableStateOf(prefs.notifyOnBlock) }
    var autoUpdate by remember { mutableStateOf(prefs.autoUpdateCheck) }
    var showShare by remember { mutableStateOf(false) }
    if (showShare) ShareDialog(onDismiss = { showShare = false })
    val log by produceState(emptyList<BlockLog.Entry>(), resume) { value = withContext(Dispatchers.IO) { BlockLog.list(ctx) } }
    val checks by produceState(emptyList<CheckLog.Entry>(), resume) { value = withContext(Dispatchers.IO) { CheckLog.list(ctx) } }
    val allowCount = remember(resume) { prefs.allowList.size }
    val home = remember { NumberClassifier.regionName(homeRegion(ctx)) ?: homeRegion(ctx) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        StatusHero(setup.screening, foreign, onSetup = onSetup, onTurnOn = { foreign = true; prefs.blockForeignUnknown = true })

        if (setup.screening && setup.recommendedMissing > 0) {
            Card(
                Modifier.fillMaxWidth().clickable(onClick = onSetup),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("おすすめの設定があと ${setup.recommendedMissing} つあります", style = MaterialTheme.typography.titleSmall)
                        Text("かんたん設定で済ませられます", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        }

        StatsCard(log)
        RecentHistory(checks, onAll = { onHistory(HistoryFilter.ALL) })

        SectionTitle("ブロックの設定")
        Card(Modifier.fillMaxWidth()) {
            SwitchRow(Icons.Filled.Public, "海外からの着信をブロック", "${home}以外の番号（+1 など）。電話帳・許可リストにある番号は通します。鳴らさずに切り、通話履歴には残ります", foreign) {
                foreign = it; prefs.blockForeignUnknown = it
            }
            HorizontalDivider()
            SwitchRow(Icons.Filled.VisibilityOff, "非通知もブロック", "番号を出さない着信もすべて切ります", hidden) { hidden = it; prefs.blockHidden = it }
            HorizontalDivider()
            SwitchRow(Icons.Filled.Notifications, "ブロックしたら知らせる", "音なしの通知でお知らせします", notify) { notify = it; prefs.notifyOnBlock = it }
            HorizontalDivider()
            NavRow("許可リスト", if (allowCount == 0) "海外の番号でも通す番号（いまはなし）" else "海外の番号でも通す番号（$allowCount 件）") { onOpen(Page.ALLOW) }
        }

        SectionTitle("アプリ")
        Card(Modifier.fillMaxWidth()) {
            NavRow("アップデートを確認", "今の版：${BuildConfig.VERSION_NAME}", onUpdate)
            HorizontalDivider()
            SwitchRow(null, "アップデートを自動で確認", "1日ごとに確認し、新しい版があれば通知します", autoUpdate) { autoUpdate = it; prefs.autoUpdateCheck = it }
            HorizontalDivider()
            NavRow("このアプリを共有", "家族などに入れてもらうためのリンク") { showShare = true }
            HorizontalDivider()
            NavRow("かんたん設定", "必要な設定をもう一度確かめる", onSetup)
            HorizontalDivider()
            NavRow("このアプリについて", null) { onOpen(Page.ABOUT) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun StatusHero(screening: Boolean, foreignOn: Boolean, onSetup: () -> Unit, onTurnOn: () -> Unit) {
    val ok = screening && foreignOn
    Card(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        colors = CardDefaults.cardColors(containerColor = if (ok) SafeGreen else AlertRed),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).background(Color.White.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (ok) Icons.Filled.GppGood else Icons.Filled.GppMaybe, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(if (ok) "海外からの着信をブロック中" else "ブロックしていません", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !screening -> "設定がまだ済んでいません"
                            !foreignOn -> "ブロックがオフになっています"
                            else -> "海外の番号は、鳴る前に自動で切ります"
                        },
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }
            if (!ok) {
                Button(
                    onClick = if (!screening) onSetup else onTurnOn,
                    modifier = Modifier.padding(top = 12.dp).fillMaxWidth(),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = AlertRed),
                ) { Text(if (!screening) "かんたん設定を始める" else "ブロックをオンにする", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun StatsCard(log: List<BlockLog.Entry>) {
    val todayStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val weekStart = todayStart - 6 * 24 * 3600_000L
    Card(Modifier.fillMaxWidth()) {
        Text("ブロックした着信", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Stat("今日", log.count { it.time >= todayStart }, Modifier.weight(1f))
            Stat("7日間", log.count { it.time >= weekStart }, Modifier.weight(1f))
            Stat("合計", log.size, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(label: String, count: Int, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$count", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 最近調べた着信（通したものも）。アプリが動いているか分かるように */
@Composable
private fun RecentHistory(checks: List<CheckLog.Entry>, onAll: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("最近の着信", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (checks.isNotEmpty()) TextButton(onClick = onAll) { Text("すべて見る") }
        }
        if (checks.isEmpty()) {
            Text(
                "まだ着信がありません。着信があると、ブロックしたものも通したものもここに出ます。",
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "最後に調べた着信：${formatWhen(checks.first().time)}（ちゃんと動いています）",
                style = MaterialTheme.typography.bodySmall, color = SafeGreen,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            val recent = checks.take(5)
            val names = rememberContactNames(recent.map { it.number }, recent.first().time)
            recent.forEach { HistoryRow(it, names[it.number]) }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun HistoryRow(
    e: CheckLog.Entry,
    name: String?,
    onDelete: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val shownNumber = remember(e.number) { displayNumber(ctx, e.number) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = if (onDelete != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val color = if (e.blocked) AlertRed else SafeGreen
            Box(Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)) {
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
        extra?.invoke()
    }
}

@Composable
private fun SwitchRow(icon: ImageVector?, title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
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

// ================= 着信の記録 =================

enum class HistoryFilter(val label: String) { ALL("すべて"), BLOCKED("ブロック"), PASSED("通した") }

@Composable
private fun HistoryPage(filter: HistoryFilter, onFilter: (HistoryFilter) -> Unit) {
    val ctx = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val all by produceState(emptyList<CheckLog.Entry>(), reload) { value = withContext(Dispatchers.IO) { CheckLog.list(ctx) } }
    val list = when (filter) {
        HistoryFilter.ALL -> all
        HistoryFilter.BLOCKED -> all.filter { it.blocked }
        HistoryFilter.PASSED -> all.filter { !it.blocked }
    }
    val names = rememberContactNames(all.map { it.number }, reload)
    var allow by remember { mutableStateOf(Prefs(ctx).allowList) }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("記録をすべて消しますか") },
            text = { Text("ブロックした数の集計もゼロに戻ります。") },
            confirmButton = {
                TextButton(onClick = { CheckLog.clear(ctx); BlockLog.clear(ctx); confirmClear = false; reload++ }) { Text("消す") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("やめる") } },
        )
    }
    LazyColumn {
        item {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryFilter.entries.forEach { f ->
                    FilterChip(selected = f == filter, onClick = { onFilter(f) }, label = { Text(f.label) })
                }
            }
        }
        if (list.isEmpty()) {
            item { Text("記録はありません", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(list, key = { "${it.time}_${it.number}" }) { e ->
            HistoryRow(
                e, names[e.number],
                onDelete = {
                    CheckLog.remove(ctx, e.time, e.number)
                    if (e.blocked) BlockLog.remove(ctx, e.time, e.number) // ブロックした数の集計からも消す
                    reload++
                },
                extra = if (e.blocked && e.reason == CheckLog.REASON_FOREIGN) {
                    {
                        Row(Modifier.padding(start = 76.dp)) {
                            if (e.number in allow) {
                                Text("許可リストに入れました（次から通します）", style = MaterialTheme.typography.bodySmall, color = SafeGreen, modifier = Modifier.padding(vertical = 8.dp))
                            } else {
                                TextButton(onClick = {
                                    val p = Prefs(ctx)
                                    p.allowList = p.allowList + e.number
                                    allow = p.allowList
                                }) { Text("次から通す（許可リストへ）") }
                            }
                        }
                    }
                } else null,
            )
            HorizontalDivider()
        }
        item {
            Text(
                "着信があるたびに、このアプリが番号を調べた結果です（新しい順、最大 500 件）。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            if (all.isNotEmpty()) TextButton(onClick = { confirmClear = true }, Modifier.padding(horizontal = 8.dp)) { Text("記録をすべて消す") }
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
    val names = rememberContactNames(list, list.size)
    Column(Modifier.padding(16.dp)) {
        Text(
            "ここに入れた海外の番号はブロックせずに通します。電話帳にある番号は、ここに入れなくても通します。国内の番号は、もともとブロックしません。",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("+1 202 555 0100") }, singleLine = true)
            Button(onClick = {
                val info = NumberClassifier.classify(input, homeRegion(ctx))
                when {
                    input.isBlank() -> Unit
                    !info.international -> Toast.makeText(ctx, "国内の番号は、もともとブロックしません", Toast.LENGTH_LONG).show()
                    else -> {
                        prefs.allowList = prefs.allowList + NumberClassifier.normalize(input, homeRegion(ctx))
                        list = prefs.allowList.sorted()
                        input = ""
                    }
                }
            }, Modifier.padding(start = 8.dp)) { Text("追加") }
        }
        if (list.isEmpty()) {
            Text("まだありません", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn {
            items(list) { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(names[n] ?: displayNumber(ctx, n))
                        if (names[n] != null) Text(displayNumber(ctx, n), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = {
                        prefs.allowList = prefs.allowList - n
                        list = prefs.allowList.sorted()
                    }) { Icon(Icons.Filled.Delete, "許可リストから外す") }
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
        Text("海外からの着信（+1 など）を、鳴る前に自動でブロックするアプリです。国内の着信は、電話帳に関係なくそのまま受けられます。電話をかける・受ける・録音は、いつもの電話アプリで行います。")
        Spacer(Modifier.height(12.dp))
        Text("しくみ", style = MaterialTheme.typography.titleSmall)
        Text("着信があると、電話アプリが鳴らす前に Android がこのアプリに番号を見せます。日本以外の国番号（+1、+44 など）なら、電話帳か許可リストにある番号を除いて、その場で切ります。", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Text("ブロックできないもの", style = MaterialTheme.typography.titleSmall)
        Text("海外から日本の番号（050 など）に見せかけてかけてくる電話は、番号からは見分けられないため、通常の着信として鳴ります。", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Text("プライバシー", style = MaterialTheme.typography.titleSmall)
        Text("番号と電話帳はスマホの中だけで調べます。どこにも送りません（アップデートの確認で GitHub に接続するだけです）。", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        Text("使っている部品", style = MaterialTheme.typography.titleSmall)
        Text("libphonenumber（Apache License 2.0）、AndroidX・Jetpack Compose（Apache License 2.0）", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Text("配布元：github.com/${Updater.REPO}", style = MaterialTheme.typography.bodySmall)
    }
}

// ================= 共有 =================

/** 最新版の APK の直リンクを、コピーまたは共有する */
@Composable
private fun ShareDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val url = Updater.LATEST_APK_URL
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("このアプリを共有") },
        text = {
            Column {
                Text("このリンクを開くと、いつも最新版の着信ガード（APK）をダウンロードできます。")
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(10.dp),
                ) { Text(url, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(10.dp))
                Text(
                    "入れる人は、ダウンロードした APK を開いて「この提供元のアプリを許可」をオンにします。入れたあと、かんたん設定に沿って設定します。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "着信ガード")
                    .putExtra(Intent.EXTRA_TEXT, "海外からの着信（+1 など）を鳴る前にブロックするアプリ「着信ガード」です。\n$url")
                tryStart(ctx, Intent.createChooser(send, "着信ガードを共有"))
                onDismiss()
            }) { Text("共有") }
        },
        dismissButton = {
            TextButton(onClick = {
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newPlainText("着信ガード", url))
                // Android 13 以降はコピーしたことを端末が表示するので、それより前だけ知らせる
                if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(ctx, "リンクをコピーしました", Toast.LENGTH_SHORT).show()
                onDismiss()
            }) { Text("リンクをコピー") }
        },
    )
}

// ================= 共通 =================

/** 表示用の番号（国内なら 070-1234-5678、海外なら +1 202-555-0100 の形） */
fun displayNumber(ctx: Context, number: String): String {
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
                .mapNotNull { n -> Contacts.lookupName(ctx, n)?.let { n to it } }.toMap()
        }
    }
    return names
}

fun tryStart(ctx: Context, intent: Intent) {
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
