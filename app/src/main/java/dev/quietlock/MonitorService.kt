package dev.quietlock

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class MonitorService : Service() {
    companion object {
        var connected by mutableStateOf(false)
            private set
        var instance: MonitorService? = null
            private set
        val policy = LockPolicy()

        val INSTALLER_PACKAGES = setOf(
            "com.google.android.packageinstaller",
            "com.android.packageinstaller"
        )

        // Settings hides TYPE_APPLICATION_OVERLAY windows, so lock it with UnlockActivity.
        val OVERLAY_BLOCKING_PACKAGES = setOf("com.android.settings")

        private const val POLL_INTERVAL_MS = 250L

        @Suppress("DEPRECATION")
        fun usageAllowed(c: Context): Boolean {
            val appOps = c.getSystemService(AppOpsManager::class.java) ?: return false
            return appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                c.packageName
            ) == AppOpsManager.MODE_ALLOWED
        }

        fun allowed(c: Context) = usageAllowed(c) && Settings.canDrawOverlays(c)

        fun isUninstallForeground(pkg: String?, activity: String?): Boolean =
            pkg != null && pkg in INSTALLER_PACKAGES &&
                activity?.contains("uninstall", ignoreCase = true) == true
    }

    private val handler = Handler(Looper.getMainLooper())
    private val vault by lazy { Vault(this) }
    private val overview by lazy {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        // Only the default launcher counts as Home; Settings also exposes a fallback HOME activity.
        val homePackages = packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.let { setOf(it) } ?: emptySet()
        OverviewTracker(homePackages)
    }
    private var cursor: Long? = null
    private val timeline by lazy { UsageTimeline(overview, policy) }
    private var fastUntil = 0L
    private var overlay: LockOverlay? = null
    private var overlayTarget: String? = null
    private var overlaySession = 0L
    private var suppressedPackage: String? = null
    private var suppressedUntil = 0L
    private var uninstallSnoozed = false
    private var lockActivityTarget: String? = null

    private fun expedite() {
        fastUntil = SystemClock.elapsedRealtime() + 1500
        handler.removeCallbacks(poll)
        handler.postAtFrontOfQueue(poll)
    }

    private val navigation = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getStringExtra("reason") !in setOf("recentapps", "homekey")) return
            // Observe the actual launcher transition before expiring the grant.
            expedite()
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                handler.removeCallbacks(poll)
                policy.clear()
                uninstallSnoozed = false
                suppressedPackage = null
                hideOverlay()
            } else {
                expedite()
            }
        }
    }

    private val userUnlocked get() = getSystemService(UserManager::class.java).isUserUnlocked
    private var monitoring = false
    private val firstUnlock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_UNLOCKED) startWhenReady()
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
        if (startWhenReady()) START_STICKY else START_NOT_STICKY

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("protection", "App protection", NotificationManager.IMPORTANCE_LOW)
        )
        // Register before checking UserManager so a simultaneous unlock cannot be lost.
        registerReceiver(firstUnlock, IntentFilter(Intent.ACTION_USER_UNLOCKED))
        foreground("QuietLock is preparing protection")
    }

    private fun foreground(title: String) {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, "protection")
            .setSmallIcon(R.drawable.shield)
            .setContentTitle(title)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else 0
        ServiceCompat.startForeground(this, 1, notification, type)
    }

    private fun startWhenReady(): Boolean {
        if (!monitoringRequested(this)) {
            stopSelf()
            return false
        }
        if (monitoring || !userUnlocked) return true
        // Always recheck the credential-protected selection after an unlock race.
        if (!vault.configured || !vault.prefs.getBoolean("monitor", false) || !allowed(this)) {
            stopSelf()
            return false
        }
        monitoring = true
        foreground("QuietLock is monitoring selected apps and uninstall attempts")
        Log.i("QuietLock", "Monitoring started")
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        val navFilter = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        ContextCompat.registerReceiver(
            this, navigation, navFilter, ContextCompat.RECEIVER_NOT_EXPORTED
        )
        instance = this
        policy.clear()
        uninstallSnoozed = false
        suppressedPackage = null
        expedite()
        return true
    }

    private val poll = object : Runnable {
        override fun run() {
            if (!allowed(this@MonitorService) || !vault.prefs.getBoolean("monitor", false)) {
                stopSelf()
                return
            }
            connected = true
            if (!getSystemService(PowerManager::class.java).isInteractive) {
                hideOverlay()
                handler.postDelayed(this, POLL_INTERVAL_MS)
                return
            }
            if (getSystemService(KeyguardManager::class.java).isDeviceLocked) {
                hideOverlay()
                handler.postDelayed(this, POLL_INTERVAL_MS)
                return
            }
            try {
                checkForeground()
            } catch (_: SecurityException) {
                stopSelf()
                return
            }
            val fast = SystemClock.elapsedRealtime() < fastUntil
            handler.postDelayed(this, if (fast) 32L else POLL_INTERVAL_MS)
        }
    }

    @Suppress("DEPRECATION")
    private fun checkForeground() {
        val now = System.currentTimeMillis()
        if ((cursor ?: now) > now) {
            timeline.resetClock()
            cursor = null
        }
        val from = cursor ?: initialUsageStart(now, SystemClock.elapsedRealtime())
        val events = getSystemService(UsageStatsManager::class.java).queryEvents(from, now) ?: return
        cursor = now - 2000

        val event = UsageEvents.Event()
        val defaultDelay = vault.prefs.getLong("delay", 0)
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg == packageName && event.className == UnlockActivity::class.java.name) continue
            if (event.eventType != UsageEvents.Event.MOVE_TO_BACKGROUND &&
                event.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND &&
                event.eventType != UsageEvents.Event.ACTIVITY_STOPPED
            ) continue
            val time = SystemClock.elapsedRealtime() - (now - event.timeStamp).coerceAtLeast(0)
            val effectiveDelay = if (pkg in INSTALLER_PACKAGES) 0L else defaultDelay
            val wasOverview = overview.inOverview
            timeline.accept(
                event.timeStamp, pkg, event.className, event.eventType,
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND, time, effectiveDelay
            )
            if (!wasOverview && overview.inOverview) {
                fastUntil = SystemClock.elapsedRealtime() + 3000
            }
        }

        val top = overview.top
        if (top == null) {
            hideOverlay()
            return
        }
        val pkg = top.first
        val activity = top.second
        val elapsed = SystemClock.elapsedRealtime()

        if (suppressedPackage != null &&
            (pkg != suppressedPackage || elapsed > suppressedUntil)
        ) {
            suppressedPackage = null
        }
        if (uninstallSnoozed && pkg !in INSTALLER_PACKAGES) {
            uninstallSnoozed = false
        }

        if (pkg == packageName) {
            lockActivityTarget = null
            hideOverlay()
            return
        }

        val uninstall = isUninstallForeground(pkg, activity)
        if (uninstall) {
            if (suppressedPackage == pkg || uninstallSnoozed) {
                hideOverlay()
                return
            }
            if (!policy.enter(pkg, elapsed, 0L)) {
                hideOverlay()
                return
            }
            // The system uninstaller hides TYPE_APPLICATION_OVERLAY windows, so use
            // the full-screen PIN Activity on top of the uninstall dialog.
            hideOverlay()
            showLockActivity(pkg, uninstall = true)
            return
        }
        if (lockActivityTarget != null && lockActivityTarget != pkg) lockActivityTarget = null

        val shouldLock = pkg in vault.locked && vault.configured &&
            policy.enter(pkg, elapsed, defaultDelay)
        if (!shouldLock) {
            if (lockActivityTarget != null) lockActivityTarget = null
            hideOverlay()
            return
        }
        if (pkg in OVERLAY_BLOCKING_PACKAGES) {
            // Settings hides non-system overlays, so cover it with the PIN Activity.
            hideOverlay()
            showLockActivity(pkg, uninstall = false)
            return
        }
        lockActivityTarget = null
        showOverlay(pkg, "App locked")
    }

    private fun showLockActivity(pkg: String, uninstall: Boolean) {
        if (lockActivityTarget == pkg) return
        lockActivityTarget = pkg
        try {
            startActivity(
                Intent(this, UnlockActivity::class.java)
                    .putExtra("package", pkg)
                    .putExtra("uninstall", uninstall)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
            )
        } catch (e: Exception) {
            Log.w("QuietLock", "Could not start lock PIN screen", e)
            lockActivityTarget = null
        }
    }

    fun onLockActivityUnlocked(pkg: String) {
        policy.unlock(pkg)
        if (pkg in INSTALLER_PACKAGES) uninstallSnoozed = true
        if (lockActivityTarget == pkg) lockActivityTarget = null
        hideOverlay()
        expedite()
    }

    fun onLockActivityBack(pkg: String) {
        if (pkg.isNotEmpty()) {
            suppressedPackage = pkg
            suppressedUntil = SystemClock.elapsedRealtime() + 1500
        }
        if (lockActivityTarget == pkg) lockActivityTarget = null
        expedite()
    }

    fun onLockActivityClosed(pkg: String) {
        if (lockActivityTarget == pkg) lockActivityTarget = null
        if (!uninstallSnoozed && pkg in INSTALLER_PACKAGES) {
            suppressedPackage = pkg
            suppressedUntil = SystemClock.elapsedRealtime() + 1000
        }
        expedite()
    }

    private fun canAcceptAuthentication(): Boolean =
        getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isDeviceLocked

    private fun showOverlay(pkg: String, title: String) {
        if (overlayTarget == pkg && overlay != null) return
        hideOverlay()
        if (!Settings.canDrawOverlays(this)) return
        val session = ++overlaySession
        overlayTarget = pkg
        val controller = LockOverlay(
            service = this,
            vault = vault,
            title = title,
            canAuthenticate = { session == overlaySession && canAcceptAuthentication() },
            onVerified = { verifiedPkg ->
                if (session == overlaySession && verifiedPkg == overlayTarget) {
                    unlockFromOverlay(verifiedPkg)
                }
            },
            onBack = {
                if (session == overlaySession && pkg == overlayTarget) {
                    sendToHomeFromOverlay(pkg)
                }
            }
        )
        try {
            controller.show(pkg)
            overlay = controller
            Log.i("QuietLock", "Overlay shown for $pkg")
        } catch (e: Exception) {
            Log.w("QuietLock", "Could not show overlay", e)
            controller.hide()
            overlayTarget = null
            overlaySession++
            if (e is WindowManager.BadTokenException || e is SecurityException) stopSelf()
        }
    }

    private fun unlockFromOverlay(pkg: String) {
        if (!canAcceptAuthentication()) return
        policy.unlock(pkg)
        if (pkg in INSTALLER_PACKAGES) uninstallSnoozed = true
        hideOverlay()
        expedite()
    }

    private fun sendToHomeFromOverlay(pkg: String) {
        suppressedPackage = pkg
        suppressedUntil = SystemClock.elapsedRealtime() + 1500
        hideOverlay()
        try {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
        expedite()
    }

    fun hideOverlay() {
        overlaySession++
        overlayTarget = null
        overlay?.hide()
        overlay = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(firstUnlock) }
        if (monitoring) {
            runCatching { unregisterReceiver(navigation) }
            runCatching { unregisterReceiver(screen) }
        }
        hideOverlay()
        lockActivityTarget = null
        instance = null
        connected = false
        policy.clear()
        uninstallSnoozed = false
        super.onDestroy()
    }
}
