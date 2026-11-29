package io.github.barista9409.phone.call

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapCalls
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.barista9409.phone.MainActivity
import io.github.barista9409.phone.data.Prefs
import io.github.barista9409.phone.recording.CallRecorder
import io.github.barista9409.phone.recording.RecordingService
import io.github.barista9409.phone.ui.CallGreen
import io.github.barista9409.phone.ui.CallRed
import io.github.barista9409.phone.ui.DialPad
import io.github.barista9409.phone.ui.PhoneTheme
import io.github.barista9409.phone.ui.RecordRed
import io.github.barista9409.phone.ui.WarnAmber
import kotlinx.coroutines.delay

/** 着信・通話中の画面 */
class InCallActivity : ComponentActivity() {

    private var proximityLock: PowerManager.WakeLock? = null
    private var pendingRecord: CallInfo? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val p = pendingRecord
        pendingRecord = null
        if (ok && p != null) startRecording(p) else if (!ok) toast("マイクの権限がないため録音できません")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximityLock = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "phone:proximity")
        }
        handleAction(intent)
        setContent { PhoneTheme { InCallScreen() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAction(intent)
    }

    /** 着信中に音量ボタンを押したら着信音を止める（標準の電話アプリと同じ） */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if ((keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) &&
            CallManager.calls.value.any { it.isRinging }
        ) {
            try {
                getSystemService(android.telecom.TelecomManager::class.java).silenceRinger()
            } catch (_: Exception) {
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        CallNotifier.screenVisible = true
        CallManager.service?.let { CallNotifier.update(it) }
    }

    override fun onPause() {
        CallNotifier.screenVisible = false
        CallManager.service?.let { CallNotifier.update(it) }
        super.onPause()
    }

    override fun onDestroy() {
        releaseProximity()
        super.onDestroy()
    }

    private fun handleAction(intent: Intent?) {
        val action = intent?.getStringExtra(EXTRA_ACTION) ?: return
        intent.removeExtra(EXTRA_ACTION)
        val ringing = CallManager.calls.value.firstOrNull { it.isRinging } ?: return
        when (action) {
            ACTION_ANSWER -> CallManager.answer(ringing.call, record = false)
            ACTION_ANSWER_RECORD -> CallManager.answer(ringing.call, record = true)
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    fun startRecording(p: CallInfo) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingRecord = p
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val prefs = Prefs(this)
        if (prefs.speakerWhileRecording && CallManager.currentRoute() == CallAudioState.ROUTE_EARPIECE) {
            CallManager.setRoute(CallAudioState.ROUTE_SPEAKER)
        }
        if (!RecordingService.start(this, p.key, p.number, p.name, prefs.recordVoiceCallSource)) {
            toast("録音を始められませんでした")
        }
    }

    fun stopRecording() = CallRecorder.stop()

    /** 耳に当てたら画面を消す（受話口で通話中のとき） */
    fun updateProximity(on: Boolean) {
        val lock = proximityLock ?: return
        if (on && !lock.isHeld) lock.acquire(3 * 60 * 60 * 1000L)
        if (!on) releaseProximity()
    }

    private fun releaseProximity() {
        proximityLock?.let { if (it.isHeld) it.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY) }
    }

    companion object {
        const val EXTRA_ACTION = "action"
        const val ACTION_ANSWER = "answer"
        const val ACTION_ANSWER_RECORD = "answer_record"

        fun start(ctx: Context) {
            try {
                ctx.startActivity(
                    Intent(ctx, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                )
            } catch (e: Exception) {
                // 裏からは開けないことがある（通知から開ける）
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

@Composable
private fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(500)
        }
    }
    return now
}

@Composable
private fun InCallScreen() {
    val ctx = LocalContext.current as InCallActivity
    val calls by CallManager.calls.collectAsState()
    val audio by CallManager.audioState.collectAsState()
    val rec by CallRecorder.state.collectAsState()
    val primary = CallManager.primary(calls)
    var lastShown by remember { mutableStateOf<CallInfo?>(null) }
    if (primary != null) lastShown = primary

    // 通話がなくなったら閉じる
    LaunchedEffect(calls.isEmpty()) {
        if (calls.isEmpty()) {
            delay(1200)
            if (CallManager.calls.value.isEmpty()) ctx.finish()
        }
    }
    // 「録音して応答」と自動録音
    LaunchedEffect(primary?.key, primary?.state) {
        if (primary != null && !rec.active && CallManager.shouldStartRecording(ctx, primary)) ctx.startRecording(primary)
    }
    // 近接センサー：受話口で通話中だけ
    val route = audio?.route ?: CallAudioState.ROUTE_EARPIECE
    LaunchedEffect(primary?.state, route) {
        val near = primary != null && !primary.isRinging && !primary.isEnded && route == CallAudioState.ROUTE_EARPIECE
        ctx.updateProximity(near)
    }

    val bg = MaterialTheme.colorScheme.surface
    Surface(Modifier.fillMaxSize(), color = bg) {
        val shown = primary ?: lastShown
        if (shown == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("通話は終了しました") }
            return@Surface
        }
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val others = calls.filter { it.key != shown.key && it.call.parent == null && !it.isEnded }
            others.forEach { o ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Text(
                        (if (o.isHolding) "保留中：" else if (o.isRinging) "着信中：" else "") + o.title,
                        Modifier.padding(12.dp),
                    )
                }
            }
            CallHeader(shown, rec)
            Spacer(Modifier.weight(1f))
            when {
                primary == null || shown.isEnded -> {
                    Text(shown.disconnectLabel ?: "通話終了", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(48.dp))
                }
                shown.state == Call.STATE_SELECT_PHONE_ACCOUNT -> SimChooser(shown)
                shown.isRinging -> RingingControls(shown, hasOtherCall = others.isNotEmpty())
                else -> ActiveControls(shown, others, audio, rec.active && rec.callKey == shown.key)
            }
        }
    }
}

@Composable
private fun CallHeader(p: CallInfo, rec: CallRecorder.State) {
    val now = rememberNow()
    val status = when {
        p.isEnded -> "通話終了"
        p.isRinging -> "着信"
        p.state == Call.STATE_DIALING || p.state == Call.STATE_CONNECTING -> "発信中…"
        p.state == Call.STATE_SELECT_PHONE_ACCOUNT -> "SIM を選んでください"
        p.isHolding -> "保留中"
        p.isActive && p.connectTime > 0 -> formatDuration(now - p.connectTime)
        else -> "通話中"
    }
    Spacer(Modifier.height(24.dp))
    Text(status, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
    Text(p.title, fontSize = 32.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    if (p.name != null && p.number != null && !p.isConference) {
        Text(p.number, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (p.international) {
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.background(WarnAmber.copy(alpha = 0.15f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Warning, null, tint = WarnAmber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("海外の番号（${p.countryName ?: "国は不明"}）", color = WarnAmber)
        }
    }
    if (rec.active && rec.callKey == p.key) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.FiberManualRecord, null, tint = RecordRed, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("録音中 ${formatDuration(now - rec.startedAt)}（${rec.sourceLabel}）", color = RecordRed)
        }
        if (rec.silent) {
            Text(
                "⚠ 音が入っていません。設定 → 録音 の「ユーザー補助をオンにする」が必要です",
                color = RecordRed, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RingingControls(p: CallInfo, hasOtherCall: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (hasOtherCall) {
            Text("応答すると、今の通話は保留になります", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
        }
        // ワンタップで録音しながら応答
        Surface(
            onClick = { CallManager.answer(p.call, record = true) },
            shape = RoundedCornerShape(50),
            color = RecordRed,
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth().height(60.dp),
        ) {
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FiberManualRecord, null)
                Spacer(Modifier.width(8.dp))
                Text("録音して応答", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(32.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundAction(Icons.Filled.CallEnd, "拒否", CallRed) { CallManager.decline(p.call) }
            RoundAction(Icons.Filled.Call, "応答", CallGreen) { CallManager.answer(p.call, record = false) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(76.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = Color.White),
        ) { Icon(icon, label, Modifier.size(34.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(label)
    }
}

@Composable
private fun SimChooser(p: CallInfo) {
    val ctx = LocalContext.current
    val sims = remember { CallActions.simAccounts(ctx) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        sims.forEach { s ->
            OutlinedButton(onClick = { p.call.phoneAccountSelected(s.handle, false) }, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                Text(s.label)
            }
        }
        Spacer(Modifier.height(16.dp))
        RoundAction(Icons.Filled.CallEnd, "やめる", CallRed) { p.call.disconnect() }
    }
}

@Composable
private fun ActiveControls(p: CallInfo, others: List<CallInfo>, audio: CallAudioState?, recording: Boolean) {
    val ctx = LocalContext.current as InCallActivity
    var showKeypad by rememberSaveable { mutableStateOf(false) }
    var dtmf by rememberSaveable { mutableStateOf("") }
    var routeMenu by remember { mutableStateOf(false) }
    val muted = audio?.isMuted == true
    val route = audio?.route ?: CallAudioState.ROUTE_EARPIECE
    val mask = audio?.supportedRouteMask ?: (CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER)
    val hasBt = mask and CallAudioState.ROUTE_BLUETOOTH != 0

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (showKeypad) {
            Text(dtmf, fontSize = 26.sp, maxLines = 1)
            DialPad(onKey = { c ->
                dtmf += c
                p.call.playDtmfTone(c)
                p.call.stopDtmfTone()
            })
            TextButton(onClick = { showKeypad = false }) { Text("キーパッドを閉じる") }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ToggleAction(if (muted) Icons.Filled.MicOff else Icons.Filled.Mic, "ミュート", muted) { CallManager.setMuted(!muted) }
                ToggleAction(Icons.Filled.Dialpad, "キーパッド", false) { showKeypad = true }
                Box {
                    val (icon, label) = when (route) {
                        CallAudioState.ROUTE_BLUETOOTH -> Icons.Filled.Bluetooth to "Bluetooth"
                        CallAudioState.ROUTE_WIRED_HEADSET -> Icons.Filled.Headset to "イヤホン"
                        else -> Icons.AutoMirrored.Filled.VolumeUp to "スピーカー"
                    }
                    ToggleAction(icon, label, route == CallAudioState.ROUTE_SPEAKER || route == CallAudioState.ROUTE_BLUETOOTH) {
                        if (hasBt) {
                            routeMenu = true
                        } else {
                            val back = if (mask and CallAudioState.ROUTE_WIRED_HEADSET != 0) CallAudioState.ROUTE_WIRED_HEADSET else CallAudioState.ROUTE_EARPIECE
                            CallManager.setRoute(if (route == CallAudioState.ROUTE_SPEAKER) back else CallAudioState.ROUTE_SPEAKER)
                        }
                    }
                    DropdownMenu(expanded = routeMenu, onDismissRequest = { routeMenu = false }) {
                        listOf(
                            CallAudioState.ROUTE_EARPIECE to "受話口",
                            CallAudioState.ROUTE_WIRED_HEADSET to "有線イヤホン",
                            CallAudioState.ROUTE_SPEAKER to "スピーカー",
                            CallAudioState.ROUTE_BLUETOOTH to "Bluetooth",
                        ).filter { mask and it.first != 0 }.forEach { (r, name) ->
                            DropdownMenuItem(text = { Text(if (r == route) "✓ $name" else name) }, onClick = {
                                routeMenu = false
                                CallManager.setRoute(r)
                            })
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                // 録音（ワンタップ。相手には知らせない）
                ToggleAction(
                    if (recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                    if (recording) "録音停止" else "録音",
                    recording,
                    activeColor = RecordRed,
                ) { if (recording) ctx.stopRecording() else ctx.startRecording(p) }
                if (p.canHold) {
                    ToggleAction(Icons.Filled.Pause, if (p.isHolding) "保留解除" else "保留", p.isHolding) {
                        if (p.isHolding) p.call.unhold() else p.call.hold()
                    }
                }
                val held = others.firstOrNull { it.isHolding }
                if (held != null) {
                    ToggleAction(Icons.Filled.SwapCalls, "切り替え", false) {
                        if (p.isActive) p.call.hold()
                        held.call.unhold()
                    }
                } else {
                    ToggleAction(Icons.Filled.PersonAdd, "通話を追加", false) {
                        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_DIALPAD).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                if (p.canMerge && others.isNotEmpty()) {
                    ToggleAction(Icons.AutoMirrored.Filled.CallMerge, "統合", false) {
                        val target = p.call.conferenceableCalls.firstOrNull()
                        if (target != null) p.call.conference(target) else p.call.mergeConference()
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        FilledIconButton(
            onClick = { CallManager.hangup(p.call) },
            modifier = Modifier.size(76.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = CallRed, contentColor = Color.White),
        ) { Icon(Icons.Filled.CallEnd, "終了", Modifier.size(34.dp)) }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ToggleAction(
    icon: ImageVector,
    label: String,
    on: Boolean,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp)) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(if (on) activeColor else MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
    }
}
