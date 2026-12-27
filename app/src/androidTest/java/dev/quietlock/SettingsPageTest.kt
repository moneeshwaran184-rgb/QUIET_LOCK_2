package dev.quietlock

import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.assertEquals

class SettingsPageTest {
 @get:Rule val compose=createComposeRule()
 @Test fun lightSettings()=verify("Light")
 @Test fun darkSettings()=verify("Dark")
 private fun verify(mode:String) {
  var length=0
  var delay=0L
  var fingerprint=false
  compose.setContent {
   QuietTheme(mode) { Surface {
    Dashboard(1,{}) {
     SettingsPage(4,false,0,true,mode,"a•••@example.org",{length=it},{fingerprint=it},{delay=it},{},{},{},{})
    }
   } }
  }
  compose.onNodeWithText("4 digits").assertIsSelected()
  compose.onNodeWithText("Instant").assertIsSelected()
  val image=compose.onRoot().captureToImage().asAndroidBitmap()
  java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,"settings-$mode.png")
   .outputStream().use {image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
  compose.onNodeWithText("6 digits").performClick()
  compose.onNodeWithText("30 sec").performScrollTo().performClick()
  compose.onNodeWithText("Fingerprint unlock").performScrollTo().performClick()
  compose.runOnIdle {
   assertEquals(6,length)
   assertEquals(30000L,delay)
   assertEquals(true,fingerprint)
  }
 }
}
