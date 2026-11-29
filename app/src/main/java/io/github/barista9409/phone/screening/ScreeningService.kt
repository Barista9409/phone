package io.github.barista9409.phone.screening

import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import io.github.barista9409.phone.Notifications
import io.github.barista9409.phone.data.Contacts
import io.github.barista9409.phone.data.Prefs
import io.github.barista9409.phone.data.homeRegion

/**
 * 着信の選別。「発信者番号 / 迷惑電話アプリ」（ROLE_CALL_SCREENING）として、電話アプリが鳴らす前に呼ばれる。
 * - 海外番号（電話帳・許可リストにないもの）→ ブロック
 * - 非通知 → ブロック（設定。既定はオフ）
 * - 国内の番号 → 連絡先に関係なく通す
 * 通したものも含めて CheckLog に記録する（動いているか確かめられるように）。
 */
class ScreeningService : CallScreeningService() {

    private data class Verdict(val blocked: Boolean, val reason: String, val number: String, val region: String?)

    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        val v = try {
            decide(details)
        } catch (e: Exception) {
            Verdict(false, CheckLog.REASON_ERROR, details.handle?.schemeSpecificPart ?: "不明", null)
        }
        if (v.blocked) {
            respondToCall(
                details,
                CallResponse.Builder()
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSkipCallLog(false)
                    .setSkipNotification(true)
                    .build(),
            )
        } else {
            respondToCall(details, CallResponse.Builder().build())
        }
        // 記録と通知は返事のあとに（着信を待たせない）
        val now = System.currentTimeMillis()
        try {
            CheckLog.add(this, CheckLog.Entry(now, v.number, v.blocked, v.reason, v.region))
            if (v.blocked) {
                val entry = BlockLog.Entry(now, v.number, if (v.reason == CheckLog.REASON_HIDDEN) REASON_HIDDEN else REASON_FOREIGN, v.region)
                if (BlockLog.add(this, entry) && Prefs(this).notifyOnBlock) Notifications.showBlocked(this, entry)
            } else if (v.reason == CheckLog.REASON_DOMESTIC || v.reason == CheckLog.REASON_HIDDEN_OK) {
                warnIfUnknown(details)
            }
        } catch (_: Exception) {
        }
    }

    private fun decide(details: Call.Details): Verdict {
        val prefs = Prefs(this)
        val number = details.handle?.schemeSpecificPart
        val hidden = details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED || number.isNullOrBlank()
        if (hidden) {
            return Verdict(prefs.blockHidden, if (prefs.blockHidden) CheckLog.REASON_HIDDEN else CheckLog.REASON_HIDDEN_OK, "非通知", null)
        }
        val info = NumberClassifier.classify(number, homeRegion(this))
        val shown = info.e164 ?: number!!
        if (!info.international) return Verdict(false, CheckLog.REASON_DOMESTIC, shown, null)
        if (!prefs.blockForeignUnknown) return Verdict(false, CheckLog.REASON_OFF, shown, info.region)
        if (prefs.allowList.any { it == shown || it == number }) return Verdict(false, CheckLog.REASON_ALLOWLIST, shown, info.region)
        // 連絡先の許可がなければ電話帳は見られないので、許可リスト以外はすべてブロック（主目的は海外着信のブロック）
        if (Contacts.isKnown(this, number)) return Verdict(false, CheckLog.REASON_CONTACT, shown, info.region)
        return Verdict(true, CheckLog.REASON_FOREIGN, shown, info.region)
    }

    /** 通した着信が電話帳にない番号なら、注意（録音のすすめ）を出す（設定。既定はオフ） */
    private fun warnIfUnknown(details: Call.Details) {
        if (!Prefs(this).warnUnknown) return
        val number = details.handle?.schemeSpecificPart
        val hidden = details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED || number.isNullOrBlank()
        if (!hidden && Contacts.isKnown(this, number)) return
        val info = NumberClassifier.classify(number, homeRegion(this))
        Notifications.showUnknownCallWarning(this, if (hidden) null else number, info)
    }

    companion object {
        const val REASON_FOREIGN = "foreign"
        const val REASON_HIDDEN = "hidden"
    }
}
