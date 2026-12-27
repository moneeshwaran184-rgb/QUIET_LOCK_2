package dev.quietlock

import org.junit.Assert.*
import org.junit.Test

class UsageTimelineTest {
 private val overview=OverviewTracker(setOf("home"))
 private val policy=LockPolicy()
 private val timeline=UsageTimeline(overview,policy)
 @Test fun delayedBootFindsAnAlreadyOpenApp() {
  val now=1_000_000L
  val start=initialUsageStart(now,75_000)
  assertEquals(now-75_000,start)
  val events=listOf(now-90_000 to "old",now-65_000 to "home",now-50_000 to "wa")
  events.filter { it.first >= start }.forEach { (time,pkg) -> event(time,pkg,"Main") }
  assertTrue(locked("wa",now))
 }
 @Test fun coldStartBoundsHistoryOnLongUptime() {
  assertEquals(700_000L,initialUsageStart(1_000_000,900_000))
 }
 private fun event(time:Long,pkg:String,screen:String,type:Int=1) =
  timeline.accept(time,pkg,screen,type,type==1,time,0)
 private fun locked(pkg:String,time:Long):Boolean {
  assertEquals(pkg,overview.top?.first)
  return policy.enter(pkg,time,0)
 }

 @Test fun pixelRecentsThenCameraAndEditor() {
  event(0,"wa","Chat")
  policy.unlock("wa")
  event(100,"home","Launcher")
  event(350,"home","Launcher",2)
  assertTrue(locked("wa",351))
  event(360,"wa","Chat",2)
  policy.unlock("wa")
  event(1800,"wa","Chat")
  // A query that still includes the old edge of the two-second window.
  event(100,"home","Launcher")
  event(350,"home","Launcher",2)
  assertFalse(locked("wa",2351))
  var last="Chat"
  for((i,next) in listOf("Camera","MediaComposer","Camera","Chat").withIndex()){
   val t=2500L+i*1000
   event(t,"wa",last,2)
   event(t,"wa",next)
   event(t+300,"wa",last,23)
   assertFalse(locked("wa",t+301))
   last=next
  }
  event(7000,"home","Launcher")
  event(7050,"home","Launcher",2)
  assertTrue(locked("wa",7051))
 }

 @Test fun instagramSameActivityCanPauseWithoutLeavingPackage() {
  event(10,"ig","Main")
  policy.unlock("ig")
  repeat(5) {
   val time=1000L+it*4000
   event(time,"ig","Main",2)
   event(time+500,"ig","Main",23)
   event(time+3000,"ig","Main")
   assertFalse(locked("ig",time+3100))
  }
 }

 @Test fun replayCannotRevokeNewGrantWhileScrolling() {
  event(10,"home","Launcher")
  event(20,"ig","Main")
  policy.unlock("ig")
  event(10,"home","Launcher")
  event(20,"ig","Main")
  assertFalse(locked("ig",2100))
 }

 @Test fun permissionPromptIsNotAnAppSwitch() {
  event(10,"wa","Chat")
  policy.unlock("wa")
  event(11,"wa","Chat",2)
  event(12,"com.google.android.permissioncontroller","Request")
  event(2000,"wa","Camera")
  assertFalse(locked("wa",2001))
 }

 @Test fun differentAppsAndScreenOffStillRelock() {
  event(10,"ig","Main")
  policy.unlock("ig")
  event(11,"wa","Camera")
  assertTrue(locked("wa",12))
  event(13,"ig","Main")
  assertTrue(locked("ig",14))
  policy.unlock("ig")
  policy.clear()
  assertTrue(locked("ig",15))
 }
}
