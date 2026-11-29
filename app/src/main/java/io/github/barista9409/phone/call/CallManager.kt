package io.github.barista9409.phone.call

import android.content.Context
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import io.github.barista9409.phone.data.Contacts
import io.github.barista9409.phone.data.Prefs
import io.github.barista9409.phone.data.homeRegion
import io.github.barista9409.phone.recording.CallRecorder
import io.github.barista9409.phone.screening.NumberClassifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

@Suppress("DEPRECATION")
fun Call.stateCompat(): Int = if (Build.VERSION.SDK_INT >= 31) details.state else state

/** 画面に出すための通話の情報 */
data class CallInfo(
    val call: Call,
    val key: String,
    val state: Int,
    val number: String?,
    val name: String?,
    val hidden: Boolean,
    val connectTime: Long,
    val international: Boolean,
    val countryName: String?,
    val canHold: Boolean,
    val canMerge: Boolean,
    val isConference: Boolean,
    val disconnectLabel: String?,
) {
    val title: String get() = name ?: if (hidden) "非通知" else (number ?: "不明")
    val isRinging get() = state == Call.STATE_RINGING
    val isActive get() = state == Call.STATE_ACTIVE
    val isHolding get() = state == Call.STATE_HOLDING
    val isEnded get() = state == Call.STATE_DISCONNECTED || state == Call.STATE_DISCONNECTING
}

object CallManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _calls = MutableStateFlow<List<CallInfo>>(emptyList())
    val calls: StateFlow<List<CallInfo>> = _calls
    val audioState = MutableStateFlow<CallAudioState?>(null)

    @Volatile var service: PhoneInCallService? = null
    private lateinit var appCtx: Context
    private val active = mutableListOf<Call>()
    private val names = ConcurrentHashMap<Call, String>()
    private val known = ConcurrentHashMap<Call, Boolean>()

    /** 応答後すぐ録音する通話（「録音して応答」） */
    private val recordOnActive = ConcurrentHashMap.newKeySet<String>()
    /** 自動録音を一度判定した通話 */
    private val autoRecordChecked = ConcurrentHashMap.newKeySet<String>()

    fun keyOf(call: Call) = System.identityHashCode(call).toString()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = changed(call)
        override fun onDetailsChanged(call: Call, details: Call.Details) = changed(call)
        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: MutableList<Call>) = changed(call)
    }

    fun onAdded(ctx: Context, call: Call) {
        appCtx = ctx.applicationContext
        synchronized(active) { if (call !in active) active.add(call) }
        call.registerCallback(callback)
        scope.launch {
            val number = call.details.handle?.schemeSpecificPart
            val name = Contacts.lookupName(appCtx, number)
            if (name != null) names[call] = name
            known[call] = name != null
            refresh()
            // 名前が分かったら通知も出し直す
            service?.let { CallNotifier.update(it) }
        }
        refresh()
    }

    fun onRemoved(call: Call) {
        call.unregisterCallback(callback)
        synchronized(active) { active.remove(call) }
        names.remove(call)
        known.remove(call)
        val key = keyOf(call)
        recordOnActive.remove(key)
        autoRecordChecked.remove(key)
        if (CallRecorder.state.value.callKey == key) CallRecorder.stop()
        refresh()
    }

    private fun changed(call: Call) {
        val state = call.stateCompat()
        val key = keyOf(call)
        if (state == Call.STATE_DISCONNECTED || state == Call.STATE_DISCONNECTING) {
            if (CallRecorder.state.value.callKey == key) CallRecorder.stop()
        }
        refresh()
        service?.let { CallNotifier.update(it) }
    }

    fun refresh() {
        val list = synchronized(active) { active.toList() }
        val region = if (::appCtx.isInitialized) homeRegion(appCtx) else "JP"
        val infos = list.map { toInfo(it, region) }
        _calls.value = infos
        if (::appCtx.isInitialized) Ringer.update(appCtx, infos)
    }

    private fun toInfo(call: Call, region: String): CallInfo {
        val d = call.details
        val number = d.handle?.schemeSpecificPart
        val hidden = d.handlePresentation != TelecomManager.PRESENTATION_ALLOWED || number.isNullOrBlank()
        val info = NumberClassifier.classify(number, region)
        val isConf = d.hasProperty(Call.Details.PROPERTY_CONFERENCE)
        return CallInfo(
            call = call,
            key = keyOf(call),
            state = call.stateCompat(),
            number = number,
            name = names[call] ?: if (isConf) "電話会議" else d.callerDisplayName?.takeIf { it.isNotBlank() },
            hidden = hidden && !isConf,
            connectTime = d.connectTimeMillis,
            international = info.international,
            countryName = NumberClassifier.regionName(info.region),
            canHold = d.can(Call.Details.CAPABILITY_HOLD) || d.can(Call.Details.CAPABILITY_SUPPORT_HOLD),
            canMerge = call.conferenceableCalls.isNotEmpty() || d.can(Call.Details.CAPABILITY_MERGE_CONFERENCE),
            isConference = isConf,
            disconnectLabel = d.disconnectCause?.label?.toString()?.takeIf { it.isNotBlank() },
        )
    }

    /** 画面で主に見せる通話（着信中＞通話中＞発信中＞保留） */
    fun primary(list: List<CallInfo> = calls.value): CallInfo? {
        val live = list.filter { it.call.parent == null }
        return live.firstOrNull { it.isRinging }
            ?: live.firstOrNull { it.isActive }
            ?: live.firstOrNull { it.state == Call.STATE_DIALING || it.state == Call.STATE_CONNECTING || it.state == Call.STATE_SELECT_PHONE_ACCOUNT }
            ?: live.firstOrNull { it.isHolding }
            ?: live.firstOrNull()
    }

    fun isKnownContact(call: Call): Boolean? = known[call]

    // ---- 操作 ----
    fun answer(call: Call, record: Boolean) {
        if (record) recordOnActive.add(keyOf(call))
        call.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun decline(call: Call) = call.reject(false, null)
    fun hangup(call: Call) = call.disconnect()

    /** この通話が始まったら録音を始めるべきか（一度だけ true を返す） */
    fun shouldStartRecording(ctx: Context, info: CallInfo): Boolean {
        if (!info.isActive) return false
        if (recordOnActive.remove(info.key)) return true
        if (!autoRecordChecked.add(info.key)) return false
        return when (Prefs(ctx).autoRecord) {
            Prefs.AUTO_RECORD_ALL -> true
            Prefs.AUTO_RECORD_UNKNOWN -> known[info.call] == false
            else -> false
        }
    }

    fun setMuted(muted: Boolean) = service?.setMuted(muted)

    @Suppress("DEPRECATION")
    fun setRoute(route: Int) = service?.setAudioRoute(route)

    @Suppress("DEPRECATION")
    fun currentRoute(): Int = audioState.value?.route ?: service?.callAudioState?.route ?: CallAudioState.ROUTE_EARPIECE
}
