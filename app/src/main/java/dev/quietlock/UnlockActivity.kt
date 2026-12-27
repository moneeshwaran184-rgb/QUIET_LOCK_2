package dev.quietlock

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Full-screen PIN gate used for the system uninstall flow. Android hides
 * TYPE_APPLICATION_OVERLAY windows over the package installer, so this Activity
 * is shown on top of the uninstall dialog instead and reuses PinLockContent.
 */
class UnlockActivity : FragmentActivity() {
    private lateinit var vault: Vault
    private var target by mutableStateOf("")
    private var uninstall = false
    private var unlockedHere = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = Vault(this)
        lifecycleScope.launch(Dispatchers.IO) { runCatching { vault.prepareVerification() } }
        readIntent(intent)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { leaveToHome() }
        })
        setContent {
            QuietTheme("Dark") {
                Surface(Modifier.fillMaxSize()) {
                    PinLockContent(
                        vault = vault,
                        title = if (uninstall) "Uninstall locked" else "App locked",
                        canAuthenticate = { canAcceptAuthentication() && target.isNotEmpty() },
                        onVerified = {
                            if (canAcceptAuthentication() && target.isNotEmpty()) {
                                unlockedHere = true
                                MonitorService.instance?.onLockActivityUnlocked(target)
                                    ?: MonitorService.policy.unlock(target)
                                finish()
                                overridePendingTransition(0, 0)
                            }
                        },
                        onForgotPin = {
                            startActivity(
                                Intent(this@UnlockActivity, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            )
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        target = intent?.getStringExtra("package") ?: ""
        uninstall = intent?.getBooleanExtra("uninstall", false) == true ||
            target in MonitorService.INSTALLER_PACKAGES
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !unlockedHere) {
            MonitorService.instance?.onLockActivityClosed(target)
            finish()
        }
    }

    override fun onDestroy() {
        if (!unlockedHere && isFinishing) {
            MonitorService.instance?.onLockActivityClosed(target)
        }
        super.onDestroy()
    }

    private fun leaveToHome() {
        MonitorService.instance?.onLockActivityBack(target)
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
        overridePendingTransition(0, 0)
    }
}
