package net.youcansing.learn2sing.audio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.MicrophonePermission
import net.youcansing.learn2sing.model.PitchDetection

/**
 * Listens to the singer: opens the microphone through the native detector and reads the
 * latest pitch estimate whenever the screen draws. As on iOS (whose sink falls back to a
 * tap), a low-latency capture that hasn't delivered anything 1.5 s after it started is
 * reopened in the ordinary mode some routes need.
 */
class PitchDetector {
    private val handle = NativeAudio.detectorCreate()
    private var running = false
    private var shouldRun = false
    private var lowLatency = true
    private var watchdog: Job? = null
    private var released = false

    var detection: PitchDetection = PitchDetection.current
        private set
    private var chosenDetection: PitchDetection? = null

    var isMicrophoneDenied by mutableStateOf(false)
        private set

    /** The MIDI pitch heard now (fractional), or null in silence. */
    val currentPitch: Double?
        get() = if (!running) null else NativeAudio.detectorPitch(handle).takeUnless { it.isNaN() }

    val lookAheadMs: Double get() = detection.extraDelayMs

    /** How long the microphone's audio takes to reach the analysis: what a clap's
     *  measured offset is short of the delay the drawn line has. */
    val lineLatencyMs: Double get() = if (lowLatency) 20.0 else 60.0

    val hasReceivedAudio: Boolean get() = running && NativeAudio.detectorHasReceivedAudio(handle)

    var detectClaps: Boolean = false
        set(value) {
            field = value
            NativeAudio.detectorSetDetectClaps(handle, value)
        }

    /** Clap onsets since the last call, in System.nanoTime() nanoseconds. */
    fun drainClaps(): LongArray = NativeAudio.detectorDrainClaps(handle)

    fun start() {
        shouldRun = true
        if (running) return
        detection = chosenDetection ?: PitchDetection.current
        // Asked before the screen opened (see `MicrophonePermission`); a way in that
        // didn't ask gets the question here, and a no is never asked again over a run.
        if (!MicrophonePermission.isGranted && !MicrophonePermission.needsAsking) {
            isMicrophoneDenied = true
            return
        }
        MicrophonePermission.request { granted ->
            if (!granted) {
                isMicrophoneDenied = true
                return@request
            }
            if (!shouldRun || released) return@request
            beginListening()
        }
    }

    private fun beginListening() {
        if (running) return
        val started = NativeAudio.detectorStart(handle, AudioRouteManager.inputDeviceId(), detection.engineValue, lowLatency)
        running = started
        if (!started) return
        if (lowLatency) {
            watchdog?.cancel()
            watchdog = AppScope.launch {
                delay(1500)
                if (running && shouldRun && !NativeAudio.detectorHasReceivedAudio(handle)) {
                    NativeAudio.detectorStop(handle)
                    running = false
                    lowLatency = false
                    beginListening()
                }
            }
        }
    }

    fun use(newDetection: PitchDetection) {
        chosenDetection = newDetection
        if (newDetection == detection) return
        detection = newDetection
        if (running) NativeAudio.detectorUse(handle, newDetection.engineValue)
    }

    fun stop() {
        shouldRun = false
        watchdog?.cancel()
        watchdog = null
        if (!running) return
        NativeAudio.detectorStop(handle)
        running = false
    }

    fun release() {
        if (released) return
        stop()
        released = true
        NativeAudio.detectorDestroy(handle)
    }
}
