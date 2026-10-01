package net.youcansing.learn2sing.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat

/** Asks for the microphone through the activity's launcher (MainActivity registers it),
 *  answering every caller waiting on the same question at once. */
object MicrophonePermission {
    lateinit var appContext: Context
    var launcher: ActivityResultLauncher<String>? = null
    private val waiting = mutableListOf<(Boolean) -> Unit>()

    val isGranted: Boolean
        get() = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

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
        val callbacks = waiting.toList()
        waiting.clear()
        callbacks.forEach { it(granted) }
    }
}
