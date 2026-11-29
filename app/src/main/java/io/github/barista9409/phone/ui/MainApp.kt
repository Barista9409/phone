package io.github.barista9409.phone.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.barista9409.phone.MainActivity
import io.github.barista9409.phone.call.CallActions
import io.github.barista9409.phone.call.SimAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Tab(val label: String) { FAVORITES("お気に入り"), RECENTS("履歴"), CONTACTS("連絡先"), KEYPAD("キーパッド") }

/** 設定の下のページ */
enum class Page { SETTINGS, BLOCKED_LOG, ALLOW_LIST, BLOCKED_NUMBERS, RECORDINGS, ABOUT }

/** 発信（SIM が 2 枚あれば選ばせる）。画面のどこからでも使う */
class Dialer(private val ctx: Context, private val onChooseSim: (String, List<SimAccount>) -> Unit) {
    fun call(number: String) {
        if (number.isBlank()) return
        if (CallActions.needsSimChoice(ctx)) onChooseSim(number, CallActions.simAccounts(ctx))
        else CallActions.placeCall(ctx, number)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp(activity: MainActivity) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.RECENTS) }
    var pages by remember { mutableStateOf(listOf<Page>()) }
    var simChoice by remember { mutableStateOf<Pair<String, List<SimAccount>>?>(null) }
    var showUpdate by remember { mutableStateOf(false) }
    val dialer = remember { Dialer(ctx) { n, sims -> simChoice = n to sims } }
    val dialNumber by activity.dialNumber
    val openPage by activity.openPage
    val resume by activity.resumeCount
    val isDefault by activity.isDefaultDialer

    LaunchedEffect(dialNumber) { if (dialNumber != null) { tab = Tab.KEYPAD; pages = emptyList() } }
    LaunchedEffect(openPage) {
        when (openPage) {
            MainActivity.OPEN_BLOCKED -> pages = listOf(Page.SETTINGS, Page.BLOCKED_LOG)
            MainActivity.OPEN_UPDATE -> { pages = listOf(Page.SETTINGS); showUpdate = true }
            MainActivity.OPEN_DIALPAD -> { pages = emptyList(); tab = Tab.KEYPAD }
        }
        activity.openPage.value = null
    }

    simChoice?.let { (number, sims) ->
        AlertDialog(
            onDismissRequest = { simChoice = null },
            title = { Text("どの SIM でかけますか") },
            text = {
                Column {
                    sims.forEach { s ->
                        TextButton(onClick = { simChoice = null; CallActions.placeCall(ctx, number, s.handle) }) { Text(s.label, fontSize = 18.sp) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { simChoice = null }) { Text("やめる") } },
        )
    }
    if (showUpdate) UpdateDialog(onDismiss = { showUpdate = false })

    val page = pages.lastOrNull()
    if (page != null) {
        BackHandler { pages = pages.dropLast(1) }
        SettingsPages(
            page = page,
            resume = resume,
            dialer = dialer,
            onOpen = { pages = pages + it },
            onBack = { pages = pages.dropLast(1) },
            onCheckUpdate = { showUpdate = true },
            activity = activity,
        )
        return
    }

    Scaffold(
        topBar = {
            if (tab != Tab.KEYPAD) {
                TopAppBar(
                    title = { Text(tab.label) },
                    actions = { IconButton(onClick = { pages = listOf(Page.SETTINGS) }) { Icon(Icons.Filled.Settings, "設定") } },
                )
            }
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.FAVORITES -> Icons.Filled.Star
                                    Tab.RECENTS -> Icons.Filled.History
                                    Tab.CONTACTS -> Icons.Filled.Contacts
                                    Tab.KEYPAD -> Icons.Filled.Dialpad
                                },
                                t.label,
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            if (!isDefault) {
                Card(
                    Modifier.padding(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("既定の電話アプリになっていません", style = MaterialTheme.typography.titleMedium)
                        Text("海外番号の自動拒否・録音を使うには、このアプリを「既定の電話アプリ」にしてください。")
                        Button(onClick = { activity.requestDefaultDialer() }, Modifier.padding(top = 8.dp)) { Text("既定の電話アプリにする") }
                    }
                }
            }
            when (tab) {
                Tab.FAVORITES -> FavoritesScreen(resume, dialer)
                Tab.RECENTS -> RecentsScreen(resume, dialer)
                Tab.CONTACTS -> ContactsScreen(resume, dialer)
                Tab.KEYPAD -> DialerScreen(
                    initial = dialNumber,
                    onConsumed = { activity.dialNumber.value = null },
                    dialer = dialer,
                    onSettings = { pages = listOf(Page.SETTINGS) },
                )
            }
        }
    }
}

// ---- 共通の部品 ----

private val AVATAR_COLORS = listOf(
    Color(0xFF5C6BC0), Color(0xFF26A69A), Color(0xFFEF6C00), Color(0xFF8D6E63),
    Color(0xFFAB47BC), Color(0xFF42A5F5), Color(0xFF66BB6A), Color(0xFFEC407A),
)

@Composable
fun Avatar(name: String, photoUri: String?, size: Dp = 44.dp) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, photoUri) {
        value = if (photoUri == null) null else withContext(Dispatchers.IO) {
            try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, Uri.parse(photoUri)))
            } catch (e: Exception) {
                null
            }
        }
    }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        val c = AVATAR_COLORS[(name.hashCode() and 0x7fffffff) % AVATAR_COLORS.size]
        Box(Modifier.size(size).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
            Text(name.trim().take(1).ifBlank { "#" }, color = Color.White, fontSize = (size.value * 0.42f).sp)
        }
    }
}

fun formatWhen(time: Long): String {
    val now = Calendar.getInstance()
    val t = Calendar.getInstance().apply { timeInMillis = time }
    val hm = SimpleDateFormat("H:mm", Locale.JAPAN).format(Date(time))
    val sameDay = now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR)
    if (sameDay) return hm
    now.add(Calendar.DAY_OF_YEAR, -1)
    val yesterday = now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR)
    if (yesterday) return "昨日 $hm"
    val sameYear = Calendar.getInstance().get(Calendar.YEAR) == t.get(Calendar.YEAR)
    return SimpleDateFormat(if (sameYear) "M/d H:mm" else "yyyy/M/d H:mm", Locale.JAPAN).format(Date(time))
}
