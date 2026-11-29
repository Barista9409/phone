package io.github.barista9409.phone

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
 * 着信の見張り役。電話をかける・受ける・録音は標準の電話アプリが受け持つ。
 * このアプリは「着信の選別アプリ」（ROLE_CALL_SCREENING）として、知らない海外番号を拒否し、
 * 知らない番号からの着信で注意（録音のすすめ）を出す。
 */
class MainActivity : ComponentActivity() {

    val openPage = mutableStateOf<String?>(null)
    val resumeCount = mutableIntStateOf(0)

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        resumeCount.intValue++
        requestMissingPermissions()
    }

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Contacts.clearCache()
        resumeCount.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent { PhoneTheme { GuardApp(this) } }
        if (!isScreeningApp()) requestScreeningRole() else requestMissingPermissions()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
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

    fun requestScreeningRole() {
        val rm = roleManager() ?: return
        if (rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) && !rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            roleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
        }
    }

    fun hasContactsPermission() = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun hasNotificationPermission() =
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun requestMissingPermissions() {
        val wanted = buildList {
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) permissionRequest.launch(wanted.toTypedArray())
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_BLOCKED = "blocked"
        const val OPEN_UPDATE = "update"
    }
}
