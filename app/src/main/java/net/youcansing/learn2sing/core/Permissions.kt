package net.youcansing.learn2sing.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat

/**
 * Asks for the microphone through the activity's launcher (MainActivity registers it),
 * answering every caller waiting on the same question at once.
 *
 * Every way into a screen that listens asks first, through [askIfNeeded], as iOS does:
 * the question goes up over the screen whose button was tapped, and that screen opens
 * once it has been answered, whichever way, rather than going up over a run whose audio
 * is already starting. Every exercise plays without the microphone too; the playback
 * screen says what is missing then (see `MicrophoneNotice`). Asked at most once a launch:
 * Android, unlike iOS, lets the question come back after a no, which it does on the next.
 */
object MicrophonePermission {
    lateinit var appContext: Context
    var launcher: ActivityResultLauncher<String>? = null
    private val waiting = mutableListOf<(Boolean) -> Unit>()
    private var wasAsked = false

    val isGranted: Boolean
        get() = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** Whether the system's question is still to be asked. */
    val needsAsking: Boolean get() = !isGranted && !wasAsked && launcher != null

    /** Asks, when the question is due, and then calls `proceed` whatever the answer. */
    fun askIfNeeded(proceed: () -> Unit) {
        if (!needsAsking) {
            proceed()
            return
        }
        request { proceed() }
    }

    fun request(callback: (Boolean) -> Unit) {
        if (isGranted) {
            callback(true)
            return
        }
        val launcher = launcher ?: return callback(false)
        waiting += callback
        if (waiting.size == 1) launcher.launch(Manifest.permission.RECORD_AUDIO)
    }

    /** Called by the activity's launcher with the answer. */
    fun answered(granted: Boolean) {
        wasAsked = true
        val callbacks = waiting.toList()
        waiting.clear()
        callbacks.forEach { it(granted) }
    }
}
