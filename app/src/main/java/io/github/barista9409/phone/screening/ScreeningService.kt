package io.github.barista9409.phone.screening

import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import io.github.barista9409.phone.Notifications
import io.github.barista9409.phone.data.Contacts
import io.github.barista9409.phone.data.Prefs
import io.github.barista9409.phone.data.homeRegion

/**
 * 着信の選別。既定の電話アプリなので、すべての着信で呼ばれる。
 * - 電話帳にない海外番号 → 拒否（設定でオフにできる）
 * - 非通知 → 拒否（設定。既定はオフ）
 * 許可リストの番号は拒否しない。
 */
class ScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        val decision = try {
            decide(details)
        } catch (e: Exception) {
            null
        }
        if (decision == null) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        respondToCall(
            details,
            CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(true)
                .build(),
        )
        if (BlockLog.add(this, decision) && Prefs(this).notifyOnBlock) Notifications.showBlocked(this, decision)
    }

    /** 拒否するなら記録の内容、通すなら null */
    private fun decide(details: Call.Details): BlockLog.Entry? {
        val prefs = Prefs(this)
        val number = details.handle?.schemeSpecificPart
        val hidden = details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED || number.isNullOrBlank()
        val now = System.currentTimeMillis()
        if (hidden) {
            return if (prefs.blockHidden) BlockLog.Entry(now, "非通知", REASON_HIDDEN, null) else null
        }
        if (!prefs.blockForeignUnknown) return null
        val region = homeRegion(this)
        val info = NumberClassifier.classify(number, region)
        if (!info.international) return null
        val normalized = info.e164 ?: number!!
        if (prefs.allowList.any { it == normalized || it == number }) return null
        if (Contacts.isKnown(this, number)) return null
        return BlockLog.Entry(now, normalized, REASON_FOREIGN, info.region)
    }

    companion object {
        const val REASON_FOREIGN = "foreign"
        const val REASON_HIDDEN = "hidden"
    }
}
