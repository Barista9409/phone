package io.github.barista9409.phone.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 通知の「拒否」「通話を終了」 */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = CallManager.primary() ?: return
        when (intent.action) {
            ACTION_DECLINE -> if (p.isRinging) CallManager.decline(p.call)
            ACTION_HANGUP -> CallManager.hangup(p.call)
        }
    }

    companion object {
        const val ACTION_DECLINE = "io.github.barista9409.phone.DECLINE"
        const val ACTION_HANGUP = "io.github.barista9409.phone.HANGUP"
    }
}
