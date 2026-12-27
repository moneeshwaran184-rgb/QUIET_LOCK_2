package dev.quietlock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable fun PinPanel(title: String, setup: Boolean = false, onSubmit: (String) -> Unit, busy: Boolean, message: String, onBiometric: (() -> Unit)? = null, autoSubmitLength: Int = 0, largeLayout: Boolean = false, selectedLength: Int? = null) {
 var length by remember { mutableIntStateOf(selectedLength ?: 6) }
 val limit=if(setup) length else if(autoSubmitLength in 4..6) autoSubmitLength else 6
 var pin by remember { mutableStateOf("") }
 var confirm by remember { mutableStateOf("") }
 var confirming by remember { mutableStateOf(false) }
 var submitted by remember { mutableIntStateOf(0) }
 LaunchedEffect(busy) { if(!busy) submitted=0 }
 fun submit() { submitted=pin.length;onSubmit(pin);pin="";confirm="";confirming=false }
 fun digit(value: String) {
  if(busy) return
  if(setup && confirming) {if(confirm.length<limit)confirm+=value}
  else if(pin.length<limit) {pin+=value;if(!setup && autoSubmitLength in 4..6 && pin.length==autoSubmitLength)submit()}
 }
 Column(Modifier.widthIn(max=if(largeLayout)440.dp else 360.dp).fillMaxWidth().padding(horizontal=if(largeLayout)16.dp else 24.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
  Image(painterResource(R.drawable.shield),"QuietLock shield",Modifier.size(40.dp))
  Text(title,style=MaterialTheme.typography.headlineSmall)
  if(setup && selectedLength==null) Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
   for(n in 4..6) FilterChip(length==n,{
    if(length!=n){length=n;pin="";confirm="";confirming=false}
   },label={Text("$n digits")},enabled=!busy)
  } else if(!setup) Text("Enter your PIN",style=MaterialTheme.typography.bodyMedium)
  if(setup) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
   FilterChip(!confirming,{confirming=false},label={Text("PIN")},enabled=!busy)
   FilterChip(confirming,{confirming=true},label={Text("Confirm PIN")},enabled=!busy && pin.length==limit)
  }
  val count=if(busy)submitted else if(confirming)confirm.length else pin.length
  Row(Modifier.height(36.dp).semantics{contentDescription="PIN entry";stateDescription="$count digits entered"},horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
   repeat(limit){index->Box(Modifier.size(12.dp).background(if(index<count)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,CircleShape))}
  }
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
   listOf(listOf("1","2","3"),listOf("4","5","6"),listOf("7","8","9"),listOf("Clear","0","Delete")).forEach{row->
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
     row.forEach{label->
      FilledTonalButton(onClick={when(label){"Clear"->if(confirming)confirm="" else pin="";"Delete"->if(confirming)confirm=confirm.dropLast(1) else pin=pin.dropLast(1);else->digit(label)}},enabled=!busy,modifier=Modifier.weight(1f).height(if(largeLayout)76.dp else 52.dp).semantics{contentDescription=if(label.length==1)"Digit $label" else label},shape=RoundedCornerShape(18.dp),contentPadding=PaddingValues(0.dp)){
       Text(label,style=if(label.length==1 && largeLayout)MaterialTheme.typography.headlineMedium else if(label.length==1)MaterialTheme.typography.headlineSmall else MaterialTheme.typography.labelLarge)
      }
     }
    }
   }
  }
  if(setup || autoSubmitLength !in 4..6)Button(onClick={submit()},enabled=!busy && pin.length in 4..6 && (!setup || (pin.length==limit && pin==confirm)),modifier=Modifier.fillMaxWidth()){Text(if(setup)"Save PIN" else "Unlock")}
  onBiometric?.let{TextButton(onClick=it,enabled=!busy){Text("Use fingerprint")}}
  if(message.isNotEmpty())Text(message,color=MaterialTheme.colorScheme.error)
 }
}


