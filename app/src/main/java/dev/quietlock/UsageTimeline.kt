package dev.quietlock

// A late boot broadcast can arrive well after the user has opened an app.
// Recover its resume event on the first scan, without replaying a previous boot.
internal fun initialUsageStart(now: Long, uptimeMs: Long): Long =
 now - uptimeMs.coerceIn(0L, 5 * 60_000L)

/** Android returns overlapping batches. Never roll the foreground back to an older event. */
class UsageTimeline(private val overview: OverviewTracker, private val policy: LockPolicy) {
 private data class Key(val pkg: String, val activity: String?, val type: Int)
 private var latest = Long.MIN_VALUE
 private val atLatest = mutableSetOf<Key>()

 fun resetClock() {
  latest = Long.MIN_VALUE
  atLatest.clear()
 }

 fun accept(timestamp: Long, pkg: String, activity: String?, type: Int,
            resumed: Boolean, elapsed: Long, delay: Long) {
  if (timestamp < latest) return
  if (timestamp > latest) {
   latest = timestamp
   atLatest.clear()
  }
  if (!atLatest.add(Key(pkg, activity, type))) return
  if (pkg == "com.android.permissioncontroller" || pkg == "com.google.android.permissioncontroller") return
  if (resumed) {
   overview.resumed(pkg, activity)
   policy.enter(pkg, elapsed, delay)
  } else {
   val wasTop = overview.top == (pkg to activity)
   overview.paused(pkg, activity)
   // The Pixel launcher can disappear without a second app resume event.
   if (wasTop) overview.top?.let { policy.enter(it.first, elapsed, delay) }
  }
 }
}
