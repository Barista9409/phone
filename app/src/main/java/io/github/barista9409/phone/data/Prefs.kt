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

    /** 電話帳にない番号から着信したとき、警告（録音のすすめ）を出す（既定オフ：国内の着信はふつうに受ける） */
    var warnUnknown: Boolean
        get() = sp.getBoolean("warn_unknown", false)
        set(v) = sp.edit().putBoolean("warn_unknown", v).apply()

    /** 許可リスト（拒否しない番号。E.164 か数字だけの形で保存） */
    var allowList: Set<String>
        get() = sp.getStringSet("allow_list", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("allow_list", v).apply()

    /** アップデートを自動で確認する（1日ごと） */
    var autoUpdateCheck: Boolean
        get() = sp.getBoolean("auto_update_check", true)
        set(v) = sp.edit().putBoolean("auto_update_check", v).apply()
}
