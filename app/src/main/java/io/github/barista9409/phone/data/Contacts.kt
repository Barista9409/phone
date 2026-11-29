package io.github.barista9409.phone.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class PhoneEntry(val number: String, val label: String)

data class Contact(
    val id: Long,
    val lookupKey: String,
    val name: String,
    val photoUri: String?,
    val starred: Boolean,
    val phones: List<PhoneEntry>,
)

object Contacts {
    private val nameCache = ConcurrentHashMap<String, String>()

    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** 番号から電話帳の名前を探す（なければ null） */
    fun lookupName(ctx: Context, number: String?): String? {
        if (number.isNullOrBlank() || !hasPermission(ctx)) return null
        nameCache[number]?.let { return it }
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return try {
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }?.also { nameCache[number] = it }
        } catch (e: Exception) {
            null
        }
    }

    /** 電話帳に登録済みの番号か */
    fun isKnown(ctx: Context, number: String?): Boolean = lookupName(ctx, number) != null

    fun clearCache() = nameCache.clear()

    /** 電話番号を持つ連絡先をすべて読む */
    fun loadAll(ctx: Context): List<Contact> {
        if (!hasPermission(ctx)) return emptyList()
        val proj = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
            ContactsContract.CommonDataKinds.Phone.STARRED,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
        )
        val map = LinkedHashMap<Long, Contact>()
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI, proj, null, null,
                ContactsContract.CommonDataKinds.Phone.SORT_KEY_PRIMARY + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val number = c.getString(5) ?: continue
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(ctx.resources, c.getInt(6), c.getString(7)).toString()
                    val existing = map[id]
                    if (existing == null) {
                        map[id] = Contact(id, c.getString(1) ?: "", c.getString(2) ?: number, c.getString(3), c.getInt(4) == 1, listOf(PhoneEntry(number, label)))
                    } else if (existing.phones.none { it.number.filter(Char::isDigit) == number.filter(Char::isDigit) }) {
                        map[id] = existing.copy(phones = existing.phones + PhoneEntry(number, label))
                    }
                }
            }
        } catch (e: Exception) {
            // 読めないときは空
        }
        return map.values.toList()
    }

    fun contactUri(c: Contact): Uri = ContactsContract.Contacts.getLookupUri(c.id, c.lookupKey)
}

/** 自分の国（SIM → ネットワーク → 端末の言語設定 → JP） */
fun homeRegion(ctx: Context): String {
    val tm = ctx.getSystemService(TelephonyManager::class.java)
    val iso = tm?.simCountryIso?.takeIf { it.isNotBlank() }
        ?: tm?.networkCountryIso?.takeIf { it.isNotBlank() }
        ?: Locale.getDefault().country.takeIf { it.isNotBlank() }
        ?: "JP"
    return iso.uppercase(Locale.ROOT)
}
