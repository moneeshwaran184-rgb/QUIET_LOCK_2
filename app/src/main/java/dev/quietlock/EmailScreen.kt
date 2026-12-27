package dev.quietlock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
fun EmailScreen(session:EmailVerification?, reset:Boolean, cancel:(()->Unit)?, verified:(String)->Unit) {
 var email by remember { mutableStateOf("") }
 var code by remember { mutableStateOf("") }
 var record by remember { mutableStateOf(false) }
 var pending by remember { mutableStateOf(session?.pending==true) }
 var busy by remember { mutableStateOf(false) }
 var error by remember { mutableStateOf("") }
 var wait by remember { mutableIntStateOf(0) }
 val scope=rememberCoroutineScope()
 LaunchedEffect(wait) { if(wait>0){delay(1000);wait--} }
 BackHandler(enabled=cancel!=null) { if(!busy) cancel?.invoke() }
 fun submit(checkCode:Boolean) {
  if(busy || session==null) return
  busy=true
  error=""
  val digits=code
  val address=email
  val share=record
  val resending=pending
  scope.launch {
   val result=withContext(Dispatchers.IO) {
    runCatching {
     when {
      checkCode -> session.verify(digits)
      resending -> session.resend() to null
      else -> session.send(address,share) to null
     }
    }.getOrDefault("network" to null)
   }
   busy=false
   pending=session.pending
   code=""
   val addressVerified=result.second
   if(addressVerified!=null) {
    verified(addressVerified)
    return@launch
   }
   error=when(result.first) {
    "sent" -> {wait=60;""}
    "invalid","send_invalid" -> "Enter a valid email address."
    "wrong" -> "Incorrect code. Check the newest email and try again."
    "expired" -> "This code expired or has no attempts left. Request another."
    "send_limited" -> "Too many requests. Wait a minute or try again later."
    "network" -> "Could not reach the email service. Check your internet connection and try again."
    else -> "Email verification is unavailable. Please try again later."
   }
  }
 }
 Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),contentAlignment=Alignment.Center) {
  Column(Modifier.widthIn(max=460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
   verticalArrangement=Arrangement.spacedBy(16.dp)) {
   Image(painterResource(R.drawable.shield),null,Modifier.size(52.dp))
   Text(when {session?.removal==true -> "Verify to uninstall";pending -> "Check your email";reset -> "Reset your PIN";else -> "Verify your email"},
    style=MaterialTheme.typography.headlineMedium)
   if(session==null || BuildConfig.OTP_URL.isBlank()) {
    Text(if(session==null) "The original recovery address is unavailable. Use your current PIN."
         else "Email verification is not configured in this build. Contact the app provider.")
   } else {
    if(pending) {
     Text("Enter the six-digit code sent to ${session.masked}. It expires in 10 minutes.")
     OutlinedTextField(code,{code=it.filter { c->c in '0'..'9' }.take(6)},
      Modifier.fillMaxWidth(),enabled=!busy,label={Text("Verification code")},singleLine=true,
      keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
    } else if(session.removal) {
     Text("Your PIN is verified. Send a code to ${session.masked} to open Android’s uninstall confirmation. Removing QuietLock deletes its local settings and stops protection.")
    } else if(reset) {
     Text("We’ll send a code to ${session.masked}, the address verified on this phone. You’ll need internet for this step.")
    } else {
     Text("Use an address you can access even when your apps are locked. It will be your only way to reset a forgotten PIN.")
     OutlinedTextField(email,{email=it.take(254)},Modifier.fillMaxWidth(),enabled=!busy,
      label={Text("Recovery email")},singleLine=true,
      keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email))
     Text("Google Apps Script sends the code. QuietLock stores your address encrypted on this phone. Everyday use works offline.",
      style=MaterialTheme.typography.bodyMedium)
     Row(verticalAlignment=Alignment.CenterVertically) {
      Checkbox(record,{record=it},enabled=!busy)
      Text("Also save my verified email and registration dates in the app owner’s private spreadsheet (optional).",
       style=MaterialTheme.typography.bodySmall)
     }
    }
    if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
    Button(onClick={submit(pending)},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),
     enabled=!busy && if(pending) code.length==6 else wait==0 && (reset || session.removal || email.isNotBlank())) {
     Text(when {busy->"Please wait…";pending->"Verify code";wait>0->"Try again in ${wait}s";else->"Send code"})
    }
    if(pending) {
     TextButton(onClick={submit(false)},enabled=!busy && wait==0) {
      Text(if(wait>0)"Resend in ${wait}s" else "Resend code")
     }
     if(!reset && !session.removal) TextButton(onClick={pending=false;code="";error=""},enabled=!busy){Text("Edit email")}
    }
   }
   if(cancel!=null) TextButton(onClick=cancel,enabled=!busy){Text("Back to PIN")}
  }
 }
}
