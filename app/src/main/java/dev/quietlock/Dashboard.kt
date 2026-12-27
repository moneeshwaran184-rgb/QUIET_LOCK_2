package dev.quietlock

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun Dashboard(tab:Int, select:(Int)->Unit, content:@Composable ColumnScope.()->Unit) {
 val colors=MaterialTheme.colorScheme
 val focus=androidx.compose.ui.platform.LocalFocusManager.current
 Column(Modifier.fillMaxSize().safeDrawingPadding()) {
  Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal=18.dp)) {
   Row(Modifier.fillMaxWidth().padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically) {
    Image(painterResource(R.drawable.shield),null,Modifier.size(34.dp))
    Spacer(Modifier.width(10.dp))
    Text(if(tab==0) "QuietLock" else "Settings", style=MaterialTheme.typography.headlineMedium,
     fontWeight=FontWeight.Bold)
    if(tab==1) {
     Spacer(Modifier.weight(1f))
     Surface(shape=RoundedCornerShape(50),color=colors.primaryContainer) {
      Text("v${BuildConfig.VERSION_NAME}",Modifier.padding(horizontal=12.dp,vertical=6.dp),
       style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,color=colors.onPrimaryContainer)
     }
    }
   }
   content()
  }
  HorizontalDivider(color=colors.outlineVariant)
  NavigationBar(containerColor=colors.surfaceContainerLow,windowInsets=WindowInsets(0,0,0,0)) {
   listOf("Apps" to R.drawable.ic_apps,"Settings" to R.drawable.ic_settings).forEachIndexed { index,(label,icon) ->
    NavigationBarItem(selected=tab==index,onClick={focus.clearFocus();select(index)},
     icon={Icon(painterResource(icon),null)},label={Text(label,fontWeight=FontWeight.SemiBold)},
     colors=NavigationBarItemDefaults.colors(indicatorColor=colors.primaryContainer,
      selectedIconColor=colors.onPrimaryContainer,selectedTextColor=colors.primary))
   }
  }
 }
}

@Composable
fun SettingGroup(content:@Composable ColumnScope.()->Unit) {
 Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainer,
  border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.38f))) {
  Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
 }
}

@Composable
fun ColumnScope.AppDirectory(
 apps:List<AppEntry>, selected:Set<String>, loading:Boolean, active:Boolean, setup:()->Unit,
 query:String, search:(String)->Unit, lockedFirst:Boolean, sort:(Boolean)->Unit,
 save:(Set<String>)->Unit
) {
 val colors=MaterialTheme.colorScheme
 val state=rememberLazyListState()
 val visible=remember(apps,query,lockedFirst,selected) {
  val matches=apps.filter{it.name.contains(query.trim(),true)}
  if(lockedFirst) matches.sortedByDescending { it.pkg in selected } else matches
 }
 LaunchedEffect(query,lockedFirst){state.scrollToItem(0)}
 Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),
  color=if(active)colors.primaryContainer else colors.tertiaryContainer) {
  Row(Modifier.padding(horizontal=18.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
   Column(Modifier.weight(1f)) {
    Text(if(active)"Protection active" else "Protection off",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
    Text(when(selected.size){0->"Select apps below";1->"1 app selected";else->"${selected.size} apps selected"},
     style=MaterialTheme.typography.bodyMedium)
   }
   if(active) Text(selected.size.toString(),style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold)
   else Button(onClick=setup){Text("Set up")}
  }
 }
 Spacer(Modifier.height(14.dp))
 OutlinedTextField(query,search,placeholder={Text("Search apps")},singleLine=true,
  shape=RoundedCornerShape(18.dp),leadingIcon={Icon(painterResource(R.drawable.ic_search),null)},
  trailingIcon=if(query.isNotEmpty()){{TextButton(onClick={search("")}){Text("Clear")}}}else null,
  modifier=Modifier.fillMaxWidth())
 Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
  FilterChip(lockedFirst,{sort(!lockedFirst)},label={Text("Locked first")})
  TextButton(onClick={save(selected+visible.map{it.pkg})},enabled=visible.any{it.pkg !in selected}){
   Text("Lock shown (${visible.size})")
  }
 }
 if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
 LazyColumn(Modifier.weight(1f),state=state,contentPadding=PaddingValues(bottom=16.dp)) {
  items(visible,key={it.pkg}) { app ->
   val locked=app.pkg in selected
   Row(Modifier.fillMaxWidth().toggleable(locked,role=Role.Switch){
    save(if(it)selected+app.pkg else selected-app.pkg)
   }.padding(horizontal=4.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
    Image(app.icon.asImageBitmap(),null,Modifier.size(42.dp))
    Text(app.name,Modifier.weight(1f).padding(horizontal=14.dp),style=MaterialTheme.typography.bodyLarge,
     fontWeight=FontWeight.Medium)
    Switch(checked=locked,onCheckedChange=null)
   }
   HorizontalDivider(Modifier.padding(start=60.dp),color=colors.outlineVariant.copy(alpha=.45f))
  }
  if(!loading && visible.isEmpty()) item{Text("No matching apps",Modifier.padding(20.dp))}
 }
}

