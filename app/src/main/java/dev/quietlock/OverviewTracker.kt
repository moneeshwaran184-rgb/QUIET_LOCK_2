package dev.quietlock

/** Pixel Overview resumes Home without pausing the activity underneath it. */
class OverviewTracker(private val homes: Set<String>) {
 private var underneath: Pair<String,String?>? = null
 val inOverview get() = underneath!=null
 var top: Pair<String,String?>? = null
  private set

 fun resumed(pkg:String, name:String?) {
  val old=top
  if(pkg !in homes) underneath=null
  else if(old!=null && old.first !in homes) underneath=old
  top=pkg to name
 }

 fun paused(pkg:String, name:String?) {
  val item=pkg to name
  if(underneath==item) underneath=null
  if(top!=item) return
  top=if(pkg in homes) underneath else null
  underneath=null
 }
}

