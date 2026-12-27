package dev.quietlock

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.*

@Composable
fun ManualUpdates(check:(()->CheckOutcome)?=null) {
 val context=LocalContext.current
 val scope=rememberCoroutineScope()
 var checking by remember { mutableStateOf(false) }
 var result by remember { mutableStateOf("") }
 var offer by remember { mutableStateOf<UpdateMetadata?>(null) }
 SettingGroup {
  Heading(R.drawable.ic_update,"App updates","Installed version ${BuildConfig.VERSION_NAME}")
  Text("QuietLock checks the website only when you tap below. You can skip any update.",
   style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
  FilledTonalButton(enabled=!checking,modifier=Modifier.fillMaxWidth(),onClick={
   if(checking) return@FilledTonalButton
   checking=true
   result=""
   scope.launch {
    val outcome=withContext(Dispatchers.IO){
     runCatching {
      check?.invoke() ?: UpdateManager(HttpsUpdateTransport(context.cacheDir)).checkForUpdates(
       BuildConfig.UPDATE_METADATA_URL,BuildConfig.VERSION_CODE,autoCheckEnabled=false,
       lastCheckedMs=0L,dismissedVersionCode=0,nowMs=System.currentTimeMillis(),isManualCheck=true)
     }.getOrElse { CheckOutcome.Failed("Could not check for updates. Try again later.") }
    }
    checking=false
    when(outcome){
     is CheckOutcome.UpdateAvailable -> offer=outcome.metadata
     is CheckOutcome.UpToDate -> result="You’re up to date."
     is CheckOutcome.Offline -> result="You’re offline. QuietLock will keep working."
     is CheckOutcome.Failed -> result=outcome.reason
     else -> result="Updates are unavailable right now."
    }
   }
  }) { Text(if(checking)"Checking…" else "Check for updates",fontWeight=FontWeight.Bold) }
  if(result.isNotBlank()) Text(result,style=MaterialTheme.typography.bodyMedium)
 }
 offer?.let { release ->
  val later={offer=null;result="Update skipped. Check again whenever you want."}
  AlertDialog(onDismissRequest=later,title={Text("QuietLock ${release.versionName} is available")},
   text={Text(release.releaseNotes.take(1200)+"\n\nDownload the signed APK in your browser or keep this version.",
    modifier=Modifier.verticalScroll(rememberScrollState()))},
   confirmButton={TextButton(onClick={
    offer=null
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(release.apkUrl))) }
     .onFailure { result="Could not open a browser. You can keep using QuietLock." }
   }){Text("Download APK")}},
   dismissButton={TextButton(onClick=later){Text("Not now")}})
 }
}
