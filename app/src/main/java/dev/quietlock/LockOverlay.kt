package dev.quietlock

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.CancellationSignal
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen TYPE_APPLICATION_OVERLAY PIN prompt hosted by MonitorService.
 * Reuses the Compose PinPanel layout and Vault verification logic.
 */
class LockOverlay(
    private val service: Context,
    private val vault: Vault,
    private val title: String,
    private val canAuthenticate: () -> Boolean,
    private val onVerified: (String) -> Unit,
    private val onBack: () -> Unit,
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    var shownPackage: String? = null
        private set

    fun show(pkg: String) {
        if (shownPackage == pkg && root != null) return
        hide()
        val themed = ContextThemeWrapper(service, R.style.LockTheme)
        val owner = OverlayLifecycleOwner()
        val rootView = OverlayRootView(themed, onBack)
        val composeView = ComposeView(themed).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        }
        rootView.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        rootView.setViewTreeLifecycleOwner(owner)
        rootView.setViewTreeViewModelStoreOwner(owner)
        rootView.setViewTreeSavedStateRegistryOwner(owner)
        owner.create()
        composeView.setContent {
            PinLockContent(
                vault = vault,
                title = title,
                canAuthenticate = canAuthenticate,
                onVerified = { onVerified(pkg) },
                onForgotPin = {
                    runCatching {
                        service.startActivity(
                            Intent(service, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                    }
                },
            )
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_SECURE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setFitInsetsTypes(0)
            }
        }
        windowManager.addView(rootView, params)
        rootView.isFocusableInTouchMode = true
        rootView.requestFocus()
        owner.resume()
        root = rootView
        lifecycleOwner = owner
        shownPackage = pkg
    }

    fun hide() {
        val view = root
        root = null
        shownPackage = null
        if (view != null) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
        lifecycleOwner?.destroy()
        lifecycleOwner = null
    }
}

private class OverlayRootView(context: Context, private val onBack: () -> Unit) :
    FrameLayout(context) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val controller = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry
        get() = controller.savedStateRegistry

    fun create() {
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() {
        if (registry.currentState == Lifecycle.State.CREATED) {
            registry.currentState = Lifecycle.State.RESUMED
        }
    }

    fun destroy() {
        if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            registry.currentState = Lifecycle.State.DESTROYED
        }
        store.clear()
    }
}

@Composable
internal fun PinLockContent(
    vault: Vault,
    title: String,
    canAuthenticate: () -> Boolean,
    onVerified: () -> Unit,
    onForgotPin: (() -> Unit)? = null,
) {
    QuietTheme("Dark") {
        Surface(Modifier.fillMaxSize()) {
            PinScreen {
                var busy by remember { mutableStateOf(false) }
                var message by remember { mutableStateOf("") }
                val scope = rememberCoroutineScope()
                val context = androidx.compose.ui.platform.LocalContext.current
                val signal = remember { CancellationSignal() }
                DisposableEffect(Unit) {
                    onDispose { signal.cancel() }
                }
                val bioEnabled = vault.prefs.getBoolean("bio", false) &&
                    biometricAvailable(context)
                if (vault.enrolled && onForgotPin != null) {
                    TextButton(
                        enabled = !busy,
                        onClick = { runCatching { onForgotPin() } }
                    ) { Text("Forgot PIN? Open QuietLock") }
                }
                PinPanel(
                    title = title,
                    onSubmit = { pin ->
                        if (!busy) {
                            busy = true
                            message = ""
                            scope.launch {
                                val good = withContext(Dispatchers.IO) {
                                    runCatching { vault.verify(pin) }.getOrDefault(false)
                                }
                                busy = false
                                if (good && canAuthenticate()) {
                                    onVerified()
                                } else if (!good) {
                                    val wait = vault.remainingSeconds()
                                    message = if (wait > 0) {
                                        "Wrong PIN. Try again in $wait seconds"
                                    } else {
                                        "Wrong PIN"
                                    }
                                }
                            }
                        }
                    },
                    busy = busy,
                    message = message,
                    onBiometric = if (bioEnabled) {
                        {
                            if (!busy) {
                                busy = true
                                message = ""
                                showBiometricPrompt(
                                    context = context,
                                    signal = signal,
                                    onSuccess = {
                                        busy = false
                                        if (canAuthenticate()) onVerified()
                                    },
                                    onError = { error ->
                                        busy = false
                                        message = error
                                    }
                                )
                            }
                        }
                    } else null,
                    autoSubmitLength = vault.pinLength,
                    largeLayout = true
                )
            }
        }
    }
}

private fun biometricAvailable(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    return runCatching {
        androidx.biometric.BiometricManager.from(context)
            .canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)
}

@Suppress("DEPRECATION")
private fun showBiometricPrompt(
    context: Context,
    signal: CancellationSignal,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        onError("Fingerprint is not available on this device.")
        return
    }
    try {
        val builder = android.hardware.biometrics.BiometricPrompt.Builder(context)
            .setTitle("Unlock QuietLock")
            .setNegativeButton("Use PIN", ContextCompat.getMainExecutor(context)) { _, _ -> }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
            )
        }
        builder.build().authenticate(
            signal,
            ContextCompat.getMainExecutor(context),
            object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?
                ) {
                    if (!signal.isCanceled) onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    if (!signal.isCanceled) {
                        onError(errString?.toString() ?: "Fingerprint authentication failed.")
                    }
                }
            }
        )
    } catch (e: Exception) {
        onError(e.message ?: "Fingerprint authentication is unavailable.")
    }
}
