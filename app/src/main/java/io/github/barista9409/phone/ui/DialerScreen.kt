package io.github.barista9409.phone.ui

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.barista9409.phone.data.Contacts
import io.github.barista9409.phone.data.Prefs
import io.github.barista9409.phone.data.homeRegion
import io.github.barista9409.phone.screening.NumberClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val TONES = mapOf(
    '0' to ToneGenerator.TONE_DTMF_0, '1' to ToneGenerator.TONE_DTMF_1, '2' to ToneGenerator.TONE_DTMF_2,
    '3' to ToneGenerator.TONE_DTMF_3, '4' to ToneGenerator.TONE_DTMF_4, '5' to ToneGenerator.TONE_DTMF_5,
    '6' to ToneGenerator.TONE_DTMF_6, '7' to ToneGenerator.TONE_DTMF_7, '8' to ToneGenerator.TONE_DTMF_8,
    '9' to ToneGenerator.TONE_DTMF_9, '*' to ToneGenerator.TONE_DTMF_S, '#' to ToneGenerator.TONE_DTMF_P,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialerScreen(initial: String?, onConsumed: () -> Unit, dialer: Dialer, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    var number by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(initial) {
        if (initial != null) {
            number = initial
            onConsumed()
        }
    }
    val tonesOn = remember { Prefs(ctx).dialpadTones }
    val tone = remember {
        try { ToneGenerator(AudioManager.STREAM_DTMF, 70) } catch (e: Exception) { null }
    }
    DisposableEffect(Unit) { onDispose { tone?.release() } }
    val contacts by produceState(emptyList<io.github.barista9409.phone.data.Contact>()) {
        value = withContext(Dispatchers.IO) { Contacts.loadAll(ctx) }
    }
    val digits = number.filter { it.isDigit() }
    val matches = if (digits.length < 2) emptyList() else contacts.flatMap { c ->
        c.phones.filter { it.number.filter(Char::isDigit).contains(digits) }.map { c to it }
    }.take(20)
    val region = remember { homeRegion(ctx) }
    val info = remember(number) { NumberClassifier.classify(number, region) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "設定") }
        }
        // 候補
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(matches) { (c, p) ->
                Row(
                    Modifier.fillMaxWidth().clickable { number = p.number }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(c.name, c.photoUri, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.label} ${p.number}", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { dialer.call(p.number) }) { Icon(Icons.Filled.Call, "発信") }
                }
            }
        }
        // 番号
        Text(
            number,
            fontSize = if (number.length > 14) 26.sp else 34.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        Box(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.Center) {
            if (info.international && number.length > 4) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, tint = WarnAmber, modifier = Modifier.size(16.dp))
                    Text(" 海外への発信（${NumberClassifier.regionName(info.region) ?: "不明"}）", color = WarnAmber, style = MaterialTheme.typography.bodySmall)
                }
            } else if (number.length >= 3 && matches.isEmpty()) {
                TextButton(onClick = { addContact(ctx, number) }) { Text("連絡先に追加") }
            }
        }
        DialPad(
            onKey = { c ->
                number += c
                if (tonesOn) TONES[c]?.let { tone?.startTone(it, 120) }
            },
            onLongKey = { c -> number += if (c == '0') '+' else c },
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            FilledIconButton(
                onClick = { dialer.call(number) },
                modifier = Modifier.size(72.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = CallGreen, contentColor = Color.White),
            ) { Icon(Icons.Filled.Call, "発信", Modifier.size(32.dp)) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (number.isNotEmpty()) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape)
                            .combinedClickable(onClick = { number = number.dropLast(1) }, onLongClick = { number = "" }),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Filled.Backspace, "1文字消す") }
                }
            }
        }
    }
}
