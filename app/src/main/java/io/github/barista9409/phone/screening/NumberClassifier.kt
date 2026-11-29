package io.github.barista9409.phone.screening

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import java.util.Locale

/** 電話番号が海外のものかを判定する（端末の外の情報は使わない。単体テストあり） */
object NumberClassifier {
    private val util: PhoneNumberUtil by lazy { PhoneNumberUtil.getInstance() }

    data class Info(
        /** 自国以外の国番号を持つ番号 */
        val international: Boolean,
        /** 国番号（判定できなければ null） */
        val countryCode: Int?,
        /** 国・地域コード（例 "US"。不明なら null） */
        val region: String?,
        /** E.164 の形（+8190...）。判定できなければ null */
        val e164: String?,
    )

    private val UNKNOWN = Info(false, null, null, null)

    /**
     * @param raw 着信番号（+1 202... / 010 1 202... / 090... など）
     * @param homeRegion 自分の国（"JP" など。SIM から取る）
     */
    fun classify(raw: String?, homeRegion: String): Info {
        if (raw.isNullOrBlank()) return UNKNOWN
        val digits = raw.filter { it.isDigit() || it == '+' }
        if (digits.isEmpty() || digits == "+") return UNKNOWN
        val home = homeRegion.uppercase(Locale.ROOT).ifBlank { "JP" }
        val homeCc = util.getCountryCodeForRegion(home)

        // 国際電話の形（+…、日本なら 010… や 00…）は、細かい形が読めなくても国番号だけで判定する
        val intlBody: String? = when {
            digits.startsWith("+") -> digits.drop(1)
            home == "JP" && digits.startsWith("010") -> digits.drop(3)
            home == "JP" && digits.startsWith("00") -> digits.drop(2)
            else -> null
        }?.filter { it.isDigit() }
        if (intlBody != null && intlBody.isNotEmpty()) {
            val p = try { util.parse("+$intlBody", "ZZ") } catch (e: NumberParseException) { null }
            if (p != null && p.countryCode != 0) {
                val cc = p.countryCode
                return Info(
                    international = cc != homeCc,
                    countryCode = cc,
                    region = util.getRegionCodeForCountryCode(cc).takeIf { it != "ZZ" },
                    e164 = util.format(p, PhoneNumberUtil.PhoneNumberFormat.E164),
                )
            }
            // 国番号も読めない国際形式：自国の国番号で始まらなければ海外とみなす
            val isHome = homeCc != 0 && intlBody.startsWith(homeCc.toString())
            return Info(international = !isHome, countryCode = null, region = null, e164 = "+$intlBody")
        }

        // 国内の形（090…、03…、0120… など）
        val parsed = try {
            util.parse(raw, home)
        } catch (e: NumberParseException) {
            return UNKNOWN
        }
        val cc = parsed.countryCode
        if (cc == 0) return UNKNOWN
        val region = util.getRegionCodeForCountryCode(cc).takeIf { it != "ZZ" }
        val e164 = util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)
        return Info(international = homeCc != 0 && cc != homeCc, countryCode = cc, region = region, e164 = e164)
    }

    /** 比べるための形（E.164。だめなら数字だけ） */
    fun normalize(raw: String?, homeRegion: String): String {
        if (raw.isNullOrBlank()) return ""
        return classify(raw, homeRegion).e164 ?: raw.filter { it.isDigit() || it == '+' }
    }

    /** 国名（日本語） */
    fun regionName(region: String?): String? {
        if (region.isNullOrBlank()) return null
        return Locale.Builder().setRegion(region).build().getDisplayCountry(Locale.JAPANESE).takeIf { it.isNotBlank() }
    }
}
