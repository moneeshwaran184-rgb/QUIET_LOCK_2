package dev.quietlock

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.assertEquals
import java.util.concurrent.atomic.AtomicInteger

class ManualUpdatesTest {
 @get:Rule val compose=createComposeRule()
 @Test fun promptOnlyOnDemandAndDismissible() {
  val calls=AtomicInteger()
  compose.setContent { QuietTheme {
   ManualUpdates {
    calls.incrementAndGet()
    CheckOutcome.UpdateAvailable(UpdateMetadata("9.9",999,"https://example.org/update.apk","a".repeat(64),"","Test update"))
   }
  } }
  compose.waitForIdle()
  assertEquals(0,calls.get())
  repeat(2) {
   compose.onNodeWithText("Check for updates").performClick()
   compose.waitUntil(5000) {compose.onAllNodesWithText("Not now").fetchSemanticsNodes().isNotEmpty()}
   compose.onNodeWithText("Not now").performClick()
   compose.onNodeWithText("Download APK").assertDoesNotExist()
   assertEquals(it+1,calls.get())
  }
 }
}
