package net.youcansing.learn2sing.settings

import android.content.pm.ActivityInfo
import net.youcansing.learn2sing.core.CurrentActivity
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.i18n.L

/** The orientation the app may turn to. The raw values are what the iOS app stores, so a
 *  restored backup carries the pick across. */
enum class OrientationLock(val raw: String) {
    None("Don't lock"),
    Portrait("Portrait"),
    Landscape("Landscape");

    val label: String get() = L(raw)

    val requestedOrientation: Int
        get() = when (this) {
            None -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            Portrait -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            Landscape -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        }

    companion object {
        const val storageKey = "orientationLock"

        fun from(raw: String?): OrientationLock? = entries.firstOrNull { it.raw == raw }

        val current: OrientationLock get() = from(Defaults.string(storageKey)) ?: None

        fun applyCurrent() {
            CurrentActivity.activity?.requestedOrientation = current.requestedOrientation
        }
    }
}
