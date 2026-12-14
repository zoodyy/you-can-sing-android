package net.youcansing.learn2sing.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.i18n.L

/**
 * The speaker and microphone picked on Settings ▸ Audio, and the device ids the audio
 * core opens its streams on. The stored values are the iOS app's ("Automatic", the
 * built-in names, or a device's name), so a restored backup means the same thing on
 * either platform; only what the screen shows says "Phone" rather than "iPhone".
 */
object AudioRouteManager {
    const val speakerKey = "selectedSpeaker"
    const val micKey = "selectedMicrophone"
    const val automatic = "Automatic"
    const val builtInSpeaker = "iPhone Speaker"
    const val builtInMic = "iPhone Microphone"

    fun displayName(option: String): String = when (option) {
        automatic -> L(automatic)
        builtInSpeaker -> L("Phone Speaker")
        builtInMic -> L("Phone Microphone")
        else -> option
    }

    private lateinit var appContext: Context
    private val audioManager: AudioManager by lazy { appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var focusRequest: AudioFocusRequest? = null
    private var usingCommunicationDevice = false

    /** Told when another app (a call, say) takes the audio over — iOS's interruption. */
    val interruptionListeners = mutableListOf<() -> Unit>()

    var outputOptions by mutableStateOf(listOf(automatic, builtInSpeaker))
        private set
    var inputOptions by mutableStateOf(listOf(automatic, builtInMic))
        private set

    val selectedSpeaker: String get() = Defaults.string(speakerKey) ?: automatic
    val selectedMic: String get() = Defaults.string(micKey) ?: builtInMic

    private val externalOutputTypes = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_AUX_LINE, AudioDeviceInfo.TYPE_DOCK,
    )
    private val externalInputTypes = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_DOCK,
    )
    private val communicationTypes = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET)

    fun init(context: Context) {
        appContext = context.applicationContext
        // Reaching the audio service and listing its devices takes a noticeable moment at launch,
        // so it happens off the main thread; the lists start out with just the built-in choices.
        Thread({
            refreshOptions()
            audioManager.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refreshOptions()
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refreshOptions()
            }, mainHandler)
        }, "audio-routes").start()
    }

    /** What a device is listed as: its own name for wireless ones, its kind otherwise. */
    private fun name(device: AudioDeviceInfo): String = when (device.type) {
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> L("Wired Headset")
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY ->
            device.productName?.toString()?.takeIf { it.isNotBlank() } ?: L("USB Audio")
        else -> device.productName?.toString()?.takeIf { it.isNotBlank() } ?: L("USB Audio")
    }

    private fun outputs() = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in externalOutputTypes }
    private fun inputs() = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type in externalInputTypes }

    fun refreshOptions() {
        if (!::appContext.isInitialized) return
        val outs = (listOf(automatic, builtInSpeaker) + outputs().map { name(it) }).distinct()
        val ins = (listOf(automatic, builtInMic) + inputs().map { name(it) }).distinct()
        mainHandler.post {
            if (outs != outputOptions) outputOptions = outs
            if (ins != inputOptions) inputOptions = ins
        }
    }

    /** The output device the player opens on; 0 lets Android route (headphones first). */
    fun outputDeviceId(): Int {
        val all = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return when (val selected = selectedSpeaker) {
            automatic -> 0
            builtInSpeaker -> all.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.id ?: 0
            else -> outputs().firstOrNull { name(it) == selected }?.id ?: 0
        }
    }

    private fun preferredInput(): AudioDeviceInfo? {
        val all = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val builtIn = all.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        return when (val selected = selectedMic) {
            builtInMic -> builtIn
            automatic -> inputs().firstOrNull() ?: builtIn
            else -> inputs().firstOrNull { name(it) == selected } ?: builtIn
        }
    }

    /** The microphone the detector opens on; 0 for the system's choice. */
    fun inputDeviceId(): Int = preferredInput()?.id ?: 0

    /** The output the sound goes to: the one picked, or with "Automatic" where Android
     *  routes it — the newest external output, the built-in speaker otherwise. */
    private fun currentOutput(): AudioDeviceInfo? {
        if (!::appContext.isInitialized) return null
        val all = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val speaker = all.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        return when (val selected = selectedSpeaker) {
            builtInSpeaker -> speaker
            automatic -> outputs().lastOrNull { it.type in headphoneTypes } ?: outputs().lastOrNull() ?: speaker
            else -> outputs().firstOrNull { name(it) == selected } ?: speaker
        }
    }

    /** The microphone and speaker a run goes through, as one key: what the automatic
     *  delay keeps a history for, since each pair has a delay of its own. */
    fun devicePairKey(): String {
        fun port(device: AudioDeviceInfo?) = device?.let { "${it.type}:${it.productName}" } ?: "none"
        return port(preferredInput()) + "|" + port(currentOutput())
    }

    private val headphoneTypes = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_HEARING_AID,
    )

    /** Whether the exercise's sound goes into the singer's ears, which keeps it out of
     *  the microphone. Android can't tell a Bluetooth headset from a Bluetooth speaker,
     *  so either counts. Never with the speaker picked in Settings. */
    val playsIntoHeadphones: Boolean
        get() = selectedSpeaker != builtInSpeaker && currentOutput()?.type in headphoneTypes

    /** The device the sound plays through right now, named the way the iOS app reports
     *  it, so the statistics read the same from either: "Speaker", "Headphones",
     *  "BluetoothA2DPOutput", "BluetoothHFP", "BluetoothLE", "USBAudio"… */
    fun currentSpeaker(): ExerciseSpeaker? {
        val device = currentOutput() ?: return null
        val type = when (device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Receiver"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headphones"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BluetoothA2DPOutput"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BluetoothHFP"
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "BluetoothLE"
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USBAudio"
            AudioDeviceInfo.TYPE_HDMI -> "HDMIOutput"
            AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_AUX_LINE -> "LineOut"
            else -> "Other"
        }
        val name = if (device.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) "Speaker"
            else device.productName?.toString()?.takeIf { it.isNotBlank() } ?: type
        return ExerciseSpeaker(name, type, device.type in headphoneTypes)
    }

    /** Before an exercise: audio focus, and a Bluetooth headset's microphone switched on
     *  when it is the one picked (Android only opens those in communication mode). */
    fun configureSession() {
        requestFocus()
        val input = preferredInput()
        if (input != null && input.type in communicationTypes) {
            val device = audioManager.availableCommunicationDevices.firstOrNull { it.type == input.type }
            if (device != null && audioManager.setCommunicationDevice(device)) usingCommunicationDevice = true
        }
    }

    fun configurePlaybackSession() = requestFocus()

    fun deactivateSession() {
        if (usingCommunicationDevice) {
            audioManager.clearCommunicationDevice()
            usingCommunicationDevice = false
        }
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun requestFocus() {
        if (focusRequest != null) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    interruptionListeners.toList().forEach { it() }
                }
            }
            .build()
        audioManager.requestAudioFocus(request)
        focusRequest = request
    }
}
