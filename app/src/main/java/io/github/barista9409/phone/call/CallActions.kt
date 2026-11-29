package io.github.barista9409.phone.call

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.widget.Toast

data class SimAccount(val handle: PhoneAccountHandle, val label: String)

object CallActions {

    fun isDefaultDialer(ctx: Context): Boolean {
        val rm = ctx.getSystemService(RoleManager::class.java)
        return rm != null && rm.isRoleHeld(RoleManager.ROLE_DIALER)
    }

    fun isScreeningApp(ctx: Context): Boolean {
        val rm = ctx.getSystemService(RoleManager::class.java) ?: return false
        return !rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) || rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    /** 発信できる SIM（2 枚以上あるときに選ばせる） */
    @SuppressLint("MissingPermission")
    fun simAccounts(ctx: Context): List<SimAccount> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val tm = ctx.getSystemService(TelecomManager::class.java) ?: return emptyList()
        return try {
            tm.callCapablePhoneAccounts.mapNotNull { h ->
                val acc = tm.getPhoneAccount(h) ?: return@mapNotNull null
                SimAccount(h, acc.label?.toString() ?: "SIM")
            }
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /** 既定の SIM が決まっていて、選ばせる必要がないか */
    @SuppressLint("MissingPermission")
    fun needsSimChoice(ctx: Context): Boolean {
        val accounts = simAccounts(ctx)
        if (accounts.size < 2) return false
        val tm = ctx.getSystemService(TelecomManager::class.java) ?: return false
        return try {
            tm.getDefaultOutgoingPhoneAccount("tel") == null
        } catch (e: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun placeCall(ctx: Context, number: String, account: PhoneAccountHandle? = null) {
        val clean = number.trim()
        if (clean.isEmpty()) return
        if (ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(ctx, "電話をかける権限がありません", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = Uri.fromParts("tel", clean, null)
        val tm = ctx.getSystemService(TelecomManager::class.java)
        try {
            val extras = Bundle()
            if (account != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, account)
            tm.placeCall(uri, extras)
        } catch (e: SecurityException) {
            ctx.startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
