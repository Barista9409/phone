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
import io.github.barista9409.phone.call.CallActions
import io.github.barista9409.phone.data.Contacts
import io.github.barista9409.phone.ui.MainApp
import io.github.barista9409.phone.ui.PhoneTheme

class MainActivity : ComponentActivity() {

    /** 画面に伝える状態 */
    val dialNumber = mutableStateOf<String?>(null)
    val openPage = mutableStateOf<String?>(null)
    val resumeCount = mutableIntStateOf(0)
    val isDefaultDialer = mutableStateOf(false)

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefaultDialer.value = CallActions.isDefaultDialer(this)
        if (isDefaultDialer.value && !requestScreeningRoleOnce()) requestMissingPermissions()
    }

    private val screeningRoleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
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
        setContent { PhoneTheme { MainApp(this) } }
        when {
            !CallActions.isDefaultDialer(this) -> requestDefaultDialer()
            requestScreeningRoleOnce() -> Unit
            else -> requestMissingPermissions()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        isDefaultDialer.value = CallActions.isDefaultDialer(this)
        resumeCount.intValue++
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.action == Intent.ACTION_DIAL || intent.action == Intent.ACTION_VIEW) {
            val number = intent.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
            dialNumber.value = number ?: ""
        }
        intent.getStringExtra(EXTRA_OPEN)?.let {
            openPage.value = it
            intent.removeExtra(EXTRA_OPEN)
        }
    }

    fun requestDefaultDialer() {
        val rm = getSystemService(RoleManager::class.java) ?: return
        if (rm.isRoleAvailable(RoleManager.ROLE_DIALER) && !rm.isRoleHeld(RoleManager.ROLE_DIALER)) {
            roleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER))
        }
    }

    /**
     * 着信の選別アプリ（ROLE_CALL_SCREENING）にもなる。
     * 別のアプリ（元の電話アプリなど）がこの役割を持っていると、こちらの選別サービスが呼ばれないため。
     * 頼んだら true
     */
    fun requestScreeningRole(): Boolean {
        val rm = getSystemService(RoleManager::class.java) ?: return false
        if (!rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) || rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) return false
        screeningRoleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
        return true
    }

    /** 起動時に自動で頼むのは 1 回だけ（断られたら設定画面から） */
    private fun requestScreeningRoleOnce(): Boolean {
        val sp = getSharedPreferences("settings", MODE_PRIVATE)
        if (sp.getBoolean("asked_screening_role", false)) return false
        sp.edit().putBoolean("asked_screening_role", true).apply()
        return requestScreeningRole()
    }

    fun requestMissingPermissions() {
        val wanted = buildList {
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.WRITE_CALL_LOG)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.READ_MEDIA_AUDIO) else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) permissionRequest.launch(wanted.toTypedArray())
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_BLOCKED = "blocked"
        const val OPEN_UPDATE = "update"
        const val OPEN_DIALPAD = "dialpad"
    }
}
