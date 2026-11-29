package io.github.barista9409.phone.data

import android.content.Context
import android.content.SharedPreferences

/** 設定。SharedPreferences にそのまま保存する */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 電話帳に未登録の海外番号を自動で拒否する */
    var blockForeignUnknown: Boolean
        get() = sp.getBoolean("block_foreign_unknown", true)
        set(v) = sp.edit().putBoolean("block_foreign_unknown", v).apply()

    /** 非通知・番号不明の着信を拒否する */
    var blockHidden: Boolean
        get() = sp.getBoolean("block_hidden", false)
        set(v) = sp.edit().putBoolean("block_hidden", v).apply()

    /** 拒否したときに通知を出す（音なし） */
    var notifyOnBlock: Boolean
        get() = sp.getBoolean("notify_on_block", true)
        set(v) = sp.edit().putBoolean("notify_on_block", v).apply()

    /** 許可リスト（拒否しない番号。E.164 か数字だけの形で保存） */
    var allowList: Set<String>
        get() = sp.getStringSet("allow_list", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("allow_list", v).apply()

    /** 録音を始めたら自動でスピーカーにする（相手の声もマイクで拾うため） */
    var speakerWhileRecording: Boolean
        get() = sp.getBoolean("speaker_while_recording", true)
        set(v) = sp.edit().putBoolean("speaker_while_recording", v).apply()

    /** 自動録音：0=しない 1=電話帳にない番号 2=すべて */
    var autoRecord: Int
        get() = sp.getInt("auto_record", AUTO_RECORD_OFF)
        set(v) = sp.edit().putInt("auto_record", v).apply()

    /** 録音の方式：false=マイク（確実） true=通話音声を直接（対応機種のみ。だめならマイクに切り替え） */
    var recordVoiceCallSource: Boolean
        get() = sp.getBoolean("record_voice_call_source", false)
        set(v) = sp.edit().putBoolean("record_voice_call_source", v).apply()

    /** キーパッドの音 */
    var dialpadTones: Boolean
        get() = sp.getBoolean("dialpad_tones", true)
        set(v) = sp.edit().putBoolean("dialpad_tones", v).apply()

    /** アップデートを自動で確認する（1日ごと） */
    var autoUpdateCheck: Boolean
        get() = sp.getBoolean("auto_update_check", true)
        set(v) = sp.edit().putBoolean("auto_update_check", v).apply()

    /** 最初の案内を見たか */
    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    companion object {
        const val AUTO_RECORD_OFF = 0
        const val AUTO_RECORD_UNKNOWN = 1
        const val AUTO_RECORD_ALL = 2
    }
}
