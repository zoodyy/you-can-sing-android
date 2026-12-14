package net.youcansing.learn2sing

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import net.youcansing.learn2sing.screens.AppShell
import net.youcansing.learn2sing.core.CurrentActivity
import net.youcansing.learn2sing.core.MicrophonePermission
import net.youcansing.learn2sing.settings.OrientationLock

class MainActivity : ComponentActivity() {
    private val microphoneRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        MicrophonePermission.answered(it)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CurrentActivity.activity = this
        // A launch marked as a test (`--ez testAccount true`) reports its account as one.
        if (intent?.getBooleanExtra("testAccount", false) == true) {
            net.youcansing.learn2sing.profile.TestInstall.launchedAsTest = true
        }
        MicrophonePermission.launcher = microphoneRequest
        OrientationLock.applyCurrent()
        setContent { AppShell() }
    }

    override fun onDestroy() {
        if (CurrentActivity.activity === this) CurrentActivity.activity = null
        if (MicrophonePermission.launcher === microphoneRequest) MicrophonePermission.launcher = null
        super.onDestroy()
    }
}
