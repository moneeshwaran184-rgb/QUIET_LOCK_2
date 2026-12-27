package dev.quietlock

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*

class RecoveryTest {
 @get:Rule val compose=createComposeRule()
 @Before fun emulatorOnly(){
  Assume.assumeTrue(android.os.Build.HARDWARE in setOf("ranchu","goldfish"))
 }
 @Test fun localBindingSurvivesPinChange() {
  val context=InstrumentationRegistry.getInstrumentation().targetContext
  val v=Vault(context)
  v.prefs.edit().clear().commit()
  try {
   v.setPin("4268")
   v.locked=setOf("example.app")
   v.registerEmail("owner@example.org")
   assertFalse(v.prefs.all.values.any { it.toString().contains("owner@example.org") })
   assertTrue(runCatching{Vault(context).registerEmail("new@example.org")}.isFailure)
   v.setPin("91528")
   val fresh=Vault(context)
   assertEquals("owner@example.org",fresh.recoveryEmail())
   assertTrue(fresh.verify("91528"))
   assertFalse(fresh.verify("4268"))
   assertEquals(setOf("example.app"),fresh.locked)
  } finally {v.prefs.edit().clear().commit()}
 }
 @Test fun resetUsesFixedAddressAndRequiresMatchingCode() {
  var verified=""
  val id="00000000-0000-0000-0000-000000000001"
  val session=EmailVerification("owner@example.org") {
   check(it.email=="owner@example.org" && it.purpose=="reset")
   when {
    it.action=="send" -> CodeResult("sent",id)
    it.code=="034567" -> CodeResult("verified",id)
    else -> CodeResult("wrong")
   }
  }
  compose.setContent { QuietTheme { EmailScreen(session,true,{}){verified=it} } }
  compose.onNodeWithText("Recovery email").assertDoesNotExist()
  compose.onNodeWithText("Send code").performClick()
  compose.waitUntil(5000){compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()}
  compose.onNode(hasSetTextAction()).performTextInput("999999")
  compose.onNodeWithText("Verify code").performClick()
  compose.waitUntil(5000){compose.onAllNodesWithText("Incorrect code",substring=true).fetchSemanticsNodes().isNotEmpty()}
  compose.runOnIdle { assertEquals("",verified) }
  compose.onNode(hasSetTextAction()).performTextInput("034567")
  compose.onNodeWithText("Verify code").performClick()
  compose.waitUntil(5000){verified=="owner@example.org"}
 }
}
