package dev.quietlock

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.app.KeyguardManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.Lifecycle
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.activity.OnBackPressedCallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.*

fun FragmentActivity.canAcceptAuthentication(): Boolean =
 lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
 getSystemService(PowerManager::class.java).isInteractive &&
 !getSystemService(KeyguardManager::class.java).isDeviceLocked

fun FragmentActivity.biometric(done: () -> Unit, error: (String) -> Unit = {}) {
 if (BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) { error("No supported fingerprint or strong biometric is enrolled."); return }
 BiometricPrompt(this,androidx.core.content.ContextCompat.getMainExecutor(this),object: BiometricPrompt.AuthenticationCallback() {
  override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { done() }
  override fun onAuthenticationError(code: Int, message: CharSequence) { error(message.toString()) }
 }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock QuietLock").setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).setNegativeButtonText("Use PIN").build())
}


data class AppEntry(val pkg: String,val name: String,val icon: android.graphics.Bitmap)

class MainActivity: FragmentActivity() {
 private var resetUntil by mutableLongStateOf(0L)
 private var authGeneration = 0
 private var authenticated by mutableStateOf(false)
 private val active get() = MonitorService.connected && MonitorService.allowed(this)
 private lateinit var vault: Vault
 private var enabling = false
 private var waitingForPermission: String? = null
 private var notificationPending = false
 private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
  notificationPending = false
  if (granted) continueEnabling()
  else cancelEnabling("Notification permission is required to keep protection running.")
 }
 override fun onResume() {
  super.onResume()
  if (enabling) {
   when (waitingForPermission) {
    "overlay" -> if (Settings.canDrawOverlays(this)) { waitingForPermission=null; continueEnabling() }
     else cancelEnabling("Display over other apps permission is required to show the lock screen.")
    "usage" -> if (MonitorService.usageAllowed(this)) { waitingForPermission=null; continueEnabling() }
     else cancelEnabling("Usage access is required to detect uninstall attempts.")
    else -> if (!notificationPending) continueEnabling()
   }
  } else resumeMonitoring(this)
 }
 override fun onPause() { authGeneration++; resetUntil=0L; authenticated=false; super.onPause() }

 private fun requestEnable() {
  vault.prefs.edit().putBoolean("monitor",true).apply()
  rememberBootChoice(this,true)
  enabling=true
  waitingForPermission=null
  notificationPending=false
  continueEnabling()
 }

 private fun continueEnabling() {
  if (!enabling) return
  when {
   !Settings.canDrawOverlays(this) -> {
    waitingForPermission="overlay"
    if (!runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }.isSuccess)
     cancelEnabling("Could not open Display over other apps settings.")
   }
   !MonitorService.usageAllowed(this) -> {
    waitingForPermission="usage"
    if (!runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }.isSuccess)
     cancelEnabling("Could not open Usage Access settings.")
   }
   Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED -> {
    notificationPending=true
    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
   }
   else -> {
    enabling=false
    waitingForPermission=null
    ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
   }
  }
 }

 private fun cancelEnabling(message: String) {
  enabling=false
  waitingForPermission=null
  notificationPending=false
  vault.prefs.edit().putBoolean("monitor",false).apply()
  rememberBootChoice(this,false)
  Toast.makeText(this,message,Toast.LENGTH_LONG).show()
 }
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState); vault=Vault(this)
  lifecycleScope.launch(Dispatchers.IO){runCatching{vault.prepareVerification()}}
  window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
  setContent {
   var mode by remember { mutableStateOf(vault.prefs.getString("theme","System")!!) }
   QuietTheme(mode) { Surface(Modifier.fillMaxSize()) {
    val scope=rememberCoroutineScope()
    var configured by remember { mutableStateOf(vault.configured) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var enrolled by remember { mutableStateOf(vault.enrolled) }
    var recovering by remember { mutableStateOf(false) }
    var removal by remember { mutableStateOf<EmailVerification?>(null) }
    var removalDeadline by remember { mutableLongStateOf(0L) }
    val registration=remember { EmailVerification(null,EmailTransport::post) }
    val resetAllowed=resetUntil>0L
    val ticket=removal
    if(ticket!=null) {
     LaunchedEffect(ticket) {
      delay((removalDeadline-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
      removal=null
      message="Uninstall verification expired. Please start again."
     }
     EmailScreen(ticket,false,{removal=null;message=""}) { email ->
      removal=null
      if(canAcceptAuthentication() && android.os.SystemClock.elapsedRealtime()<removalDeadline &&
         email==runCatching { vault.recoveryEmail() }.getOrNull()) {
       val uninstall=Intent(Intent.ACTION_DELETE,android.net.Uri.parse("package:$packageName"))
       runCatching { startActivity(uninstall) }.onFailure { message="Android could not open uninstall confirmation." }
      }
     }
    } else if(recovering && !resetAllowed) {
     val session=remember { runCatching { EmailVerification(vault.recoveryEmail(),EmailTransport::post) }.getOrNull() }
     EmailScreen(session,true,{recovering=false;message=""}) { address ->
      if(canAcceptAuthentication() && address==runCatching { vault.recoveryEmail() }.getOrNull()){
       resetUntil=android.os.SystemClock.elapsedRealtime()+120000L
       recovering=false
       message=""
      }
     }
    } else if(!enrolled && (!configured || authenticated)) {
     // Upgrading users must prove the current PIN before binding an address.
     EmailScreen(registration,false,if(configured) ({authenticated=false}) else null) { address ->
      if(canAcceptAuthentication() && (!configured || authenticated)) {
       runCatching { vault.registerEmail(address) }.onSuccess {
        enrolled=true
        message=""
       }.onFailure { message="Could not save the recovery address. Please verify again." }
      }
     }
     if(message.isNotBlank()) Text(message,Modifier.safeDrawingPadding().padding(16.dp))
    } else if(!configured || !authenticated || resetAllowed) {
     if(resetAllowed) {
      androidx.activity.compose.BackHandler { if(!busy) resetUntil=0L }
      LaunchedEffect(resetUntil) {
       delay((resetUntil-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
       resetUntil=0L
      }
     }
     PinScreen {
      if(resetAllowed) TextButton(onClick={resetUntil=0L},enabled=!busy){Text("Cancel")}
      else if(configured && enrolled) TextButton(onClick={recovering=true;message=""},enabled=!busy){Text("Forgot PIN?")}
      else if(configured) Text("Enter your current PIN to set up email recovery.",Modifier.padding(16.dp))
      key(configured,resetAllowed) {
       val setup=!configured || resetAllowed
       PinPanel(when {resetAllowed->"Choose a new PIN";configured->"Welcome back";else->"Create your PIN"},setup,{ pin ->
        val generation=authGeneration
        if(resetAllowed && android.os.SystemClock.elapsedRealtime()>=resetUntil) {
         resetUntil=0L
         message="Verification expired. Request a new code."
        } else {
         busy=true
         scope.launch {
          val result=withContext(Dispatchers.IO) {
           runCatching {
            if(setup){check(enrolled);vault.setPin(pin);true} else vault.verify(pin)
           }
          }
          busy=false
          if(result.getOrDefault(false) && setup){configured=true;resetUntil=0L;MonitorService.policy.clear()}
          if(result.getOrDefault(false) && generation==authGeneration && canAcceptAuthentication()) {
           authenticated=true
           message=""
          } else message=if(vault.remainingSeconds()>0) "Try again in ${vault.remainingSeconds()} seconds" else "PIN could not be verified. Try again."
         }
        }
       },busy,message,if(!setup && enrolled && vault.prefs.getBoolean("bio",false)) {{
        val generation=authGeneration
        biometric({if(generation==authGeneration && canAcceptAuthentication())authenticated=true},{message=it})
       }} else null,autoSubmitLength=if(setup)0 else vault.pinLength,largeLayout=true)
      }
     }
    } else {
     var tab by rememberSaveable { mutableIntStateOf(0) }
     var selected by remember { mutableStateOf(vault.locked) }
     var query by remember { mutableStateOf("") }
     var lockedFirst by rememberSaveable { mutableStateOf(false) }
     var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
     var loading by remember { mutableStateOf(true) }
     var disclosure by remember { mutableStateOf(false) }
     var changePin by remember { mutableStateOf(false) }
     var removing by remember { mutableStateOf(false) }
     var requestedLength by remember { mutableIntStateOf(vault.pinLength.coerceIn(4,6)) }
     var savedLength by remember { mutableIntStateOf(vault.pinLength) }
     var changeAuthorized by remember { mutableStateOf(false) }
     LaunchedEffect(Unit) {
      apps=withContext(Dispatchers.IO) {
       val excluded=mutableSetOf(packageName,"com.android.systemui")
       val home=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
       packageManager.resolveActivity(home,PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.let{excluded.add(it)}
       val telecom=getSystemService(android.telecom.TelecomManager::class.java)
       telecom.defaultDialerPackage?.let{excluded.add(it)}
       packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
        .distinctBy{it.activityInfo.packageName}.filter{it.activityInfo.packageName !in excluded}.mapNotNull {
         runCatching { AppEntry(it.activityInfo.packageName,it.loadLabel(packageManager).toString(),it.loadIcon(packageManager).toBitmap(48,48)) }.getOrNull()
        }.sortedBy{it.name.lowercase()}
      };loading=false
     }
     if(removing) {
      androidx.activity.compose.BackHandler { if(!busy) removing=false }
      PinScreen {
       TextButton(onClick={removing=false;message=""},enabled=!busy){Text("Cancel")}
       Text("Next, verify your registered email.",style=MaterialTheme.typography.bodyMedium)
       PinPanel("PIN to uninstall",largeLayout=true,autoSubmitLength=vault.pinLength,
        busy=busy,message=message,onSubmit={ pin ->
         val generation=authGeneration
         busy=true
         scope.launch {
          val email=withContext(Dispatchers.IO) {
           runCatching { if(vault.verify(pin)) vault.recoveryEmail() else null }.getOrNull()
          }
          busy=false
          if(email!=null && generation==authGeneration && canAcceptAuthentication() && authenticated){
           removalDeadline=android.os.SystemClock.elapsedRealtime()+10*60_000L
           removal=EmailVerification(email,EmailTransport::post,removal=true)
           authenticated=false
           message=""
          } else message=if(vault.remainingSeconds()>0) "Try again in ${vault.remainingSeconds()} seconds" else "Could not verify your PIN and registered address."
         }
        })
      }
     } else if(changePin) {
      androidx.activity.compose.BackHandler { if(!busy) changePin=false }
      Surface(Modifier.fillMaxSize()) {
       PinScreen {
        TextButton(onClick={changePin=false},enabled=!busy){Text("Cancel")}
        key(changeAuthorized) {
         PinPanel(
          if(changeAuthorized) "New $requestedLength-digit PIN" else "Verify current PIN",
          setup=changeAuthorized, largeLayout=true, selectedLength=requestedLength,
          autoSubmitLength=if(changeAuthorized)0 else vault.pinLength,
          busy=busy,message=message,onSubmit={pin->
           val saving=changeAuthorized
           busy=true
           scope.launch {
            val result=withContext(Dispatchers.IO){
             runCatching{if(saving){vault.setPin(pin);true}else vault.verify(pin)}
            }
            busy=false
            if(result.getOrDefault(false)){
             if(saving){savedLength=vault.pinLength;changePin=false;MonitorService.policy.clear()}
             else changeAuthorized=true
             message=""
            }else message="Could not verify. Retry after ${vault.remainingSeconds()} seconds."
           }
          })
        }
       }
      }
     } else Dashboard(tab,{tab=it}) {
      androidx.activity.compose.BackHandler(enabled=tab==1){tab=0}
      if(tab==0) {
       AppDirectory(apps,selected,loading,active,{disclosure=true},query,{query=it},lockedFirst,{lockedFirst=it}) {
        selected=it
        vault.locked=it
        MonitorService.policy.clear()
       }
      } else {
       var bio by remember{mutableStateOf(vault.prefs.getBoolean("bio",false))}
       var delay by remember{mutableLongStateOf(vault.prefs.getLong("delay",0))}
       val address=remember { runCatching { EmailVerification(vault.recoveryEmail(),EmailTransport::post).masked }.getOrDefault("Unavailable") }
       SettingsPage(savedLength,bio,delay,active,mode,address,
        changePin={n-> requestedLength=n;changeAuthorized=false;message="";changePin=true },
        biometric={bio=it;vault.prefs.edit().putBoolean("bio",it).apply()},
        relock={delay=it;vault.prefs.edit().putLong("delay",it).apply();MonitorService.policy.clear()},
        monitor={enabled->
         if(enabled) disclosure=true else {
          enabling=false
          waitingForPermission=null
          notificationPending=false
          vault.prefs.edit().putBoolean("monitor",false).apply()
          rememberBootChoice(this@MainActivity,false)
          stopService(Intent(this@MainActivity,MonitorService::class.java))
         }
        },
        theme={mode=it;vault.prefs.edit().putString("theme",it).apply()},
        usage={startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))},
        uninstall={message="";removing=true})
      }
     }
     if(disclosure) AlertDialog(onDismissRequest={disclosure=false},title={Text("Allow app monitoring")},text={Text("QuietLock uses Usage Access to detect when an app uninstall screen opens and Display over other apps to show the PIN lock on top. Notifications keep the protection service visible on Android 13 and newer. Grant Display over other apps, Usage Access and notification permission when asked. Monitoring can briefly lag or stop if Android restricts it.")},confirmButton={TextButton(onClick={
      disclosure=false
      requestEnable()
     }){Text("Agree and continue")}},dismissButton={TextButton(onClick={disclosure=false}){Text("Cancel")}})
    }
   } }
  }
 }
}

@Composable
internal fun PinScreen(content: @Composable ColumnScope.() -> Unit) {
 BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
  Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min=maxHeight),
   verticalArrangement=Arrangement.Bottom,horizontalAlignment=Alignment.CenterHorizontally,content=content)
 }
}











