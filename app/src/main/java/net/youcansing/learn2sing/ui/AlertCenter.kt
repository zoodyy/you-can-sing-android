package net.youcansing.learn2sing.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** An app-wide alert raised from outside any screen (an account block noticed by a
 *  background upload); the root of the UI shows it. */
object AlertCenter {
    class Alert(val title: String, val message: String)

    var current by mutableStateOf<Alert?>(null)
        private set

    fun show(title: String, message: String) {
        current = Alert(title, message)
    }

    fun dismiss() {
        current = null
    }
}
