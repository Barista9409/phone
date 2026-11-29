package io.github.barista9409.phone.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.barista9409.phone.data.CallLogEntry
import io.github.barista9409.phone.data.CallLogRepo
import io.github.barista9409.phone.data.Contact
import io.github.barista9409.phone.data.Contacts
import io.github.barista9409.phone.data.homeRegion
import io.github.barista9409.phone.screening.NumberClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun EmptyMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun rememberContacts(resume: Int): List<Contact>? {
    val ctx = LocalContext.current
    val list by produceState<List<Contact>?>(null, resume) {
        value = withContext(Dispatchers.IO) { Contacts.loadAll(ctx) }
    }
    return list
}

// ---------------- お気に入り ----------------
@Composable
fun FavoritesScreen(resume: Int, dialer: Dialer) {
    val ctx = LocalContext.current
    val all = rememberContacts(resume) ?: return
    val favs = all.filter { it.starred }
    if (favs.isEmpty()) {
        EmptyMessage("お気に入りはまだありません。\n連絡先アプリで ☆ を付けた人がここに出ます。")
        return
    }
    LazyVerticalGrid(GridCells.Adaptive(110.dp), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp)) {
        items(favs, key = { it.id }) { c ->
            @OptIn(ExperimentalFoundationApi::class)
            Column(
                Modifier
                    .padding(8.dp)
                    .combinedClickable(
                        onClick = { c.phones.firstOrNull()?.let { dialer.call(it.number) } },
                        onLongClick = { openContact(ctx, c) },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Avatar(c.name, c.photoUri, 72.dp)
                Spacer(Modifier.size(6.dp))
                Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                c.phones.firstOrNull()?.let { Text(it.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

// ---------------- 履歴 ----------------
@Composable
fun RecentsScreen(resume: Int, dialer: Dialer) {
    val ctx = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val entries by produceState<List<CallLogEntry>?>(null, resume, reload) {
        value = withContext(Dispatchers.IO) { CallLogRepo.load(ctx) }
    }
    val list = entries ?: return
    if (!CallLogRepo.hasPermission(ctx)) {
        EmptyMessage("通話履歴を読む権限がありません。")
        return
    }
    if (list.isEmpty()) {
        EmptyMessage("通話履歴はありません")
        return
    }
    val region = remember { homeRegion(ctx) }
    LazyColumn(Modifier.fillMaxSize()) {
        items(list, key = { it.id }) { e ->
            RecentRow(e, region, dialer, onChanged = { reload++ })
            HorizontalDivider(Modifier.padding(start = 72.dp))
        }
    }
}

@Composable
private fun RecentRow(e: CallLogEntry, region: String, dialer: Dialer, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val info = remember(e.number) { NumberClassifier.classify(e.number, region) }
    val missed = e.type == CallLog.Calls.MISSED_TYPE
    val (icon, typeLabel) = when (e.type) {
        CallLog.Calls.OUTGOING_TYPE -> Icons.AutoMirrored.Filled.CallMade to "発信"
        CallLog.Calls.MISSED_TYPE -> Icons.AutoMirrored.Filled.CallMissed to "不在着信"
        CallLog.Calls.REJECTED_TYPE -> Icons.Filled.Block to "拒否"
        CallLog.Calls.BLOCKED_TYPE -> Icons.Filled.Block to "ブロック"
        else -> Icons.AutoMirrored.Filled.CallReceived to "着信"
    }
    val title = e.name ?: e.number.ifBlank { "非通知" }
    Row(
        Modifier.fillMaxWidth().combinedClickableCompat(onClick = { dialer.call(e.number) }, onLongClick = { menu = true })
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(title, null)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title + if (e.count > 1) " (${e.count})" else "",
                color = if (missed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, typeLabel, Modifier.size(14.dp), tint = if (missed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                val extra = if (info.international) " ・ 海外（${NumberClassifier.regionName(info.region) ?: "不明"}）" else ""
                Text("$typeLabel ・ ${formatWhen(e.date)}$extra", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "その他") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (e.number.isNotBlank()) {
                    DropdownMenuItem(text = { Text("発信") }, onClick = { menu = false; dialer.call(e.number) })
                    if (e.name == null) {
                        DropdownMenuItem(text = { Text("連絡先に追加") }, onClick = { menu = false; addContact(ctx, e.number) })
                    }
                    DropdownMenuItem(text = { Text("SMS を送る") }, onClick = {
                        menu = false
                        tryStart(ctx, Intent(Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", e.number, null)))
                    })
                    DropdownMenuItem(text = { Text("番号をコピー") }, onClick = { menu = false; copy(ctx, e.number) })
                    DropdownMenuItem(text = { Text("この番号をブロック") }, onClick = { menu = false; blockNumber(ctx, e.number) })
                }
                DropdownMenuItem(text = { Text("履歴から削除") }, onClick = {
                    menu = false
                    CallLogRepo.deleteNumber(ctx, e.number)
                    onChanged()
                })
            }
        }
    }
}

// ---------------- 連絡先 ----------------
@Composable
fun ContactsScreen(resume: Int, dialer: Dialer) {
    val ctx = LocalContext.current
    val all = rememberContacts(resume) ?: return
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf<Long?>(null) }
    if (!Contacts.hasPermission(ctx)) {
        EmptyMessage("連絡先を読む権限がありません。")
        return
    }
    val q = query.trim()
    val digits = q.filter { it.isDigit() }
    val shown = if (q.isEmpty()) all else all.filter { c ->
        c.name.contains(q, ignoreCase = true) || (digits.isNotEmpty() && c.phones.any { it.number.filter(Char::isDigit).contains(digits) })
    }
    Box(Modifier.fillMaxSize()) {
        Column {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text("名前・番号で検索") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
            if (shown.isEmpty()) EmptyMessage(if (all.isEmpty()) "連絡先がありません" else "見つかりません")
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.id }) { c ->
                    Column(
                        Modifier.fillMaxWidth()
                            .combinedClickableCompat(onClick = { expanded = if (expanded == c.id) null else c.id }, onLongClick = { openContact(ctx, c) })
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(c.name, c.photoUri)
                            Spacer(Modifier.width(14.dp))
                            Text(c.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (c.phones.size == 1) {
                                IconButton(onClick = { dialer.call(c.phones[0].number) }) { Icon(Icons.Filled.Call, "発信") }
                            }
                        }
                        if (expanded == c.id) {
                            c.phones.forEach { p ->
                                Row(Modifier.fillMaxWidth().padding(start = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(p.number)
                                        Text(p.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { dialer.call(p.number) }) { Icon(Icons.Filled.Call, "発信") }
                                }
                            }
                            Row(Modifier.padding(start = 50.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                androidx.compose.material3.TextButton(onClick = { openContact(ctx, c) }) { Text("連絡先を開く") }
                            }
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { addContact(ctx, null) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Icon(Icons.Filled.PersonAdd, "連絡先を追加") }
    }
}

// ---------------- 共通の操作 ----------------
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: () -> Unit): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)

fun tryStart(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "開けるアプリがありません", Toast.LENGTH_SHORT).show()
    }
}

fun openContact(ctx: Context, c: Contact) = tryStart(ctx, Intent(Intent.ACTION_VIEW, Contacts.contactUri(c)))

fun addContact(ctx: Context, number: String?) {
    val i = Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
    if (number != null) i.putExtra(ContactsContract.Intents.Insert.PHONE, number)
    tryStart(ctx, i)
}

fun copy(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("番号", text))
    Toast.makeText(ctx, "コピーしました", Toast.LENGTH_SHORT).show()
}

/** 端末の着信ブロック一覧に入れる（既定の電話アプリだけができる） */
fun blockNumber(ctx: Context, number: String) {
    try {
        val v = ContentValues().apply { put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number) }
        ctx.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, v)
        Toast.makeText(ctx, "$number をブロックしました", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(ctx, "ブロックできません（既定の電話アプリにしてください）", Toast.LENGTH_LONG).show()
    }
}
