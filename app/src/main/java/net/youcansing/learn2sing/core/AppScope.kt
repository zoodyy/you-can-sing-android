package net.youcansing.learn2sing.core

import android.app.Activity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.lang.ref.WeakReference

/** The app-wide main-thread scope the stores and syncs launch their work in — what the
 *  iOS app's `@MainActor` tasks run on. Lives as long as the process. */
val AppScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** The activity on screen, for the few things that need one (orientation, sharing). */
object CurrentActivity {
    private var ref: WeakReference<Activity>? = null
    var activity: Activity?
        get() = ref?.get()
        set(value) { ref = value?.let { WeakReference(it) } }
}
