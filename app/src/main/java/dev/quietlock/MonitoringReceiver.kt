package dev.quietlock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.util.Log

class MonitoringReceiver : BroadcastReceiver() {
 override fun onReceive(context: Context, intent: Intent) {
  if (intent.action in setOf(Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED,
      Intent.ACTION_MY_PACKAGE_REPLACED)) {
   Log.i("QuietLock","Received ${intent.action}")
   resumeMonitoring(context)
  }
 }
}

// Only the opt-in flag is available before first unlock. Never move the vault.
private fun bootPrefs(context: Context) = context.createDeviceProtectedStorageContext()
 .getSharedPreferences("monitoring_boot", Context.MODE_PRIVATE)

fun rememberBootChoice(context: Context, enabled: Boolean) {
 bootPrefs(context).edit().putBoolean("enabled", enabled).apply()
}

fun monitoringRequested(context: Context): Boolean {
 if (!context.getSystemService(UserManager::class.java).isUserUnlocked) {
  return bootPrefs(context).getBoolean("enabled", false)
 }
 val vault = Vault(context)
 val enabled = vault.configured && vault.prefs.getBoolean("monitor", false)
 rememberBootChoice(context, enabled)
 return enabled && MonitorService.allowed(context)
}

fun resumeMonitoring(context: Context) {
 if (MonitorService.connected || !monitoringRequested(context)) return
 try {
  context.startForegroundService(Intent(context,MonitorService::class.java))
 } catch (e: IllegalStateException) {
  Log.w("QuietLock","Android blocked background start. Will retry when QuietLock opens.",e)
 } catch (e: SecurityException) {
  Log.w("QuietLock","Missing permission for app monitoring.",e)
 }
}
