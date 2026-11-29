package io.github.barista9409.phone

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import io.github.barista9409.phone.data.Contacts
import io.github.barista9409.phone.ui.GuardApp
import io.github.barista9409.phone.ui.PhoneTheme

/**
 * 着信ガード。端末の「発信者番号 / 迷惑電話アプリ」（ROLE_CALL_SCREENING）として、海外からの着信を鳴る前にブロックする。
 * 電話をかける・受ける・録音は標準の電話アプリが受け持つ。
 * 権限や役割は、起動時にまとめて頼まず「かんたん設定」で 1 つずつ説明してから頼む。
 */
class MainActivity : ComponentActivity() {

    val openPage = mutableStateOf<String?>(null)
    val resumeCount = mutableIntStateOf(0)

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        resumeCount.intValue++
    }

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        Contacts.clearCache()
        resumeCount.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent { PhoneTheme { GuardApp(this) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        Contacts.clearCache()
        resumeCount.intValue++
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(EXTRA_OPEN)?.let {
            openPage.value = it
            intent.removeExtra(EXTRA_OPEN)
        }
    }

    private fun roleManager(): RoleManager? = getSystemService(RoleManager::class.java)

    fun isScreeningApp(): Boolean {
        val rm = roleManager() ?: return false
        return rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) && rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    /** 前の版で既定の電話アプリにしていたままか */
    fun isStillDefaultDialer(): Boolean = roleManager()?.isRoleHeld(RoleManager.ROLE_DIALER) == true

    /** 「発信者番号 / 迷惑電話アプリ」にこのアプリを選んでもらう。出せないときは既定のアプリの設定を開く */
    fun requestScreeningRole() {
        val rm = roleManager()
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
            if (!rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                try {
                    roleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                    return
                } catch (_: Exception) {
                }
            } else {
                return
            }
        }
        openDefaultApps()
    }

    fun openDefaultApps() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (_: Exception) {
            openAppSettings()
        }
    }

    fun openAppSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
        }
    }

    fun hasContactsPermission() = has(Manifest.permission.READ_CONTACTS)

    fun hasNotificationPermission() = Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS)

    fun requestContacts() = requestPermissionOrOpenSettings(Manifest.permission.READ_CONTACTS)

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) requestPermissionOrOpenSettings(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /**
     * 権限を頼む。前に「許可しない」を選ばれて、もう確認画面が出せないときは、アプリの設定画面を開く。
     */
    private fun requestPermissionOrOpenSettings(p: String) {
        if (has(p)) return
        val sp = getSharedPreferences("settings", MODE_PRIVATE)
        val askedKey = "asked_$p"
        val askedBefore = sp.getBoolean(askedKey, false)
        if (askedBefore && !shouldShowRequestPermissionRationale(p)) {
            openAppSettings()
            return
        }
        sp.edit().putBoolean(askedKey, true).apply()
        permissionRequest.launch(p)
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_BLOCKED = "blocked"
        const val OPEN_UPDATE = "update"
    }
}
