package dev.quietlock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Heading(icon:Int, title:String, hint:String?=null) {
 val colors=MaterialTheme.colorScheme
 Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
  val accent=when(icon){
   R.drawable.ic_appearance -> colors.tertiaryContainer to colors.onTertiaryContainer
   R.drawable.ic_timer, R.drawable.ic_info -> colors.secondaryContainer to colors.onSecondaryContainer
   else -> colors.primaryContainer to colors.onPrimaryContainer
  }
  Box(Modifier.size(44.dp).background(accent.first,RoundedCornerShape(15.dp)),contentAlignment=Alignment.Center) {
   Icon(painterResource(icon),null,tint=accent.second)
  }
  Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
   Text(title,style=MaterialTheme.typography.titleMedium,fontSize=19.sp,fontWeight=FontWeight.Bold)
   if(hint!=null) Text(hint,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
  }
 }
}

@Composable
private fun Options(labels:List<String>, current:Int, select:(Int)->Unit) {
 val colors=MaterialTheme.colorScheme
 val shape=RoundedCornerShape(14.dp)
 Row(Modifier.fillMaxWidth().selectableGroup().background(colors.surfaceContainerHighest,RoundedCornerShape(18.dp))
  .padding(4.dp).height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(2.dp)){
  labels.forEachIndexed { i,label ->
   val chosen=i==current
   Box(Modifier.weight(1f).fillMaxHeight().heightIn(min=48.dp).clip(shape)
    .background(if(chosen)colors.primary else colors.surfaceContainerHighest)
    .selectable(chosen,role=Role.RadioButton,onClick={select(i)}).padding(horizontal=2.dp,vertical=8.dp),
    contentAlignment=Alignment.Center) {
    Text(label,style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,
     color=if(chosen) colors.onPrimary else colors.onSurfaceVariant)
   }
  }
 }
}

@Composable
private fun SwitchRow(label:String, value:Boolean, change:(Boolean)->Unit) {
 HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.55f))
 Row(Modifier.fillMaxWidth().toggleable(value,role=Role.Switch,onValueChange=change).heightIn(min=48.dp),
  verticalAlignment=Alignment.CenterVertically) {
  Text(label,Modifier.weight(1f),fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.titleMedium)
  Switch(value,null)
 }
}

@Composable
fun ColumnScope.SettingsPage(pinLength:Int,bio:Boolean,delay:Long,active:Boolean,mode:String,address:String,
 changePin:(Int)->Unit,biometric:(Boolean)->Unit,relock:(Long)->Unit,monitor:(Boolean)->Unit,
 theme:(String)->Unit,usage:()->Unit,uninstall:()->Unit) {
 val muted=MaterialTheme.colorScheme.onSurfaceVariant
 LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(14.dp),
  contentPadding=PaddingValues(bottom=24.dp)) {
  item { SettingGroup {
   Heading(R.drawable.ic_pin,"PIN length","Choose a length to change your PIN")
   Options(listOf("4 digits","5 digits","6 digits"),pinLength-4){changePin(it+4)}
   SwitchRow("Fingerprint unlock",bio,biometric)
  } }
  item { SettingGroup {
   Heading(R.drawable.ic_timer,"Auto-lock","After you leave a protected app")
   val delays=listOf(0L,30000L,60000L)
   Options(listOf("Instant","30 sec","1 min"),delays.indexOf(delay)){relock(delays[it])}
   Text("Your apps always lock when the screen turns off.",style=MaterialTheme.typography.bodySmall,color=muted)
   SwitchRow("App monitoring",active,monitor)
   Text("After a restart, QuietLock prepares to monitor at the first phone unlock. Android can delay startup. Check this switch if protection hasn’t resumed.",
    style=MaterialTheme.typography.bodySmall,color=muted)
  } }
  item { SettingGroup {
   Heading(R.drawable.ic_appearance,"Appearance")
   val modes=listOf("System","Light","Dark")
   Options(modes,modes.indexOf(mode)){theme(modes[it])}
  } }
  item { SettingGroup {
   Heading(R.drawable.ic_email,"Recovery email",address)
   Text("If you forget your PIN, we’ll send a code to this address. Everyday use works offline.",
    style=MaterialTheme.typography.bodyMedium,color=muted)
  } }
  item(key="updates") { ManualUpdates() }
  item { SettingGroup {
   Heading(R.drawable.ic_privacy,stringResource(R.string.privacy_title))
   Text(stringResource(R.string.privacy_summary),style=MaterialTheme.typography.bodyMedium,color=muted)
   FilledTonalButton(onClick=usage,modifier=Modifier.fillMaxWidth()){
    Text(stringResource(R.string.open_usage),fontWeight=FontWeight.Bold)
   }
  } }
  item { SettingGroup {
   Heading(R.drawable.ic_info,"Protection limits")
   Text("Android may stop monitoring. Recent app previews, notifications, split screen and brief app flashes may expose content. Keep your phone screen lock enabled.",
    style=MaterialTheme.typography.bodyMedium,color=muted)
  } }
  item { SettingGroup {
   Heading(R.drawable.ic_pin,"Remove QuietLock")
   Text("Only the button below asks for your PIN and an email code. Anyone with access to your unlocked phone can still uninstall QuietLock from the Home screen or Android Settings without either code.",
    style=MaterialTheme.typography.bodyMedium,color=muted)
   OutlinedButton(onClick=uninstall,modifier=Modifier.fillMaxWidth()){
    Text("Uninstall QuietLock",fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.error)
   }
  } }
 }
}
