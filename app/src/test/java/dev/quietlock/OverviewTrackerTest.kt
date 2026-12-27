package dev.quietlock
import org.junit.Assert.*
import org.junit.Test

class OverviewTrackerTest {
 @Test fun pixelOverviewThenCamera() {
  val tracker=OverviewTracker(setOf("home"))
  val policy=LockPolicy()
  tracker.resumed("wa","Conversation")
  policy.unlock("wa")
  repeat(2) {
   tracker.resumed("home","Launcher")
   policy.enter("home",100,0)
   tracker.paused("home","Launcher")
   assertEquals("wa",tracker.top?.first)
   assertTrue(policy.enter(tracker.top!!.first,500,0))
   policy.unlock("wa")
  }
  tracker.paused("wa","Conversation")

  tracker.resumed("wa","Camera")
  assertFalse(policy.enter(tracker.top!!.first,1000,0))
 }
 @Test fun homeDoesNotRestoreStoppedApp() {
  val t=OverviewTracker(setOf("home"))
  t.resumed("wa","Chat")
  t.resumed("home","Launcher")
  t.paused("wa","Chat")
  t.paused("home","Launcher")
  assertNull(t.top)
 }
}

