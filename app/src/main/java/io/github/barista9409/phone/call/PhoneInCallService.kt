package io.github.barista9409.phone.call

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService

/** 既定の電話アプリとして、システムから通話を受け取るサービス */
class PhoneInCallService : InCallService() {

    override fun onCreate() {
        super.onCreate()
        CallManager.service = this
        CallNotifier.update(this)
    }

    override fun onDestroy() {
        if (CallManager.service === this) CallManager.service = null
        CallNotifier.cancel(this)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.service = this
        CallManager.onAdded(this, call)
        // 着信も含めて通話画面を全画面で開く（InCallService はシステムに結び付いているので裏からでも開ける）
        InCallActivity.start(this)
        if (call.stateCompat() == Call.STATE_RINGING) {
            // 着信画面が開くのを少し待ってから通知を出す（開いていればポップアップを出さない）
            handler.postDelayed({ CallNotifier.update(this) }, 600)
        } else {
            CallNotifier.update(this)
        }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        CallManager.onRemoved(call)
        CallNotifier.update(this)
    }

    @Deprecated("Android 14 で非推奨だが、すべての版で動く")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        CallManager.audioState.value = audioState
    }
}
