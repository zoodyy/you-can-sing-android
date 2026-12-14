package net.youcansing.learn2sing.audio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.Defaults

/**
 * The device a run's sound went out through: the phone's speaker, earphones, a Bluetooth
 * headset or speaker. What `UserProfile.lastExerciseSpeaker` reports, so the statistics
 * can tell how many singers sing into headphones and how many over a speaker — the
 * setting in Settings ▸ Audio can't tell that on its own, as nearly everyone leaves it on
 * Automatic. Kept on this device alone, like everything the profile reports rather than
 * restores.
 */
@Serializable
data class ExerciseSpeaker(
    /** The device's own name, "Speaker" for the built-in one. */
    val name: String,
    /** The kind of device, in the names the iOS app reports: "Speaker", "Headphones",
     *  "BluetoothA2DPOutput", "BluetoothHFP", "BluetoothLE", "USBAudio"… */
    val type: String,
    /** Whether the sound goes into the singer's ears, as the headphones advice judges it. */
    val headphones: Boolean,
) {
    companion object {
        const val storageKey = "lastExerciseSpeaker"

        /** The device the last exercise was heard through, null before the first one. */
        val last: ExerciseSpeaker?
            get() = Defaults.element(storageKey)?.let {
                runCatching { AppJson.decodeFromJsonElement(serializer(), it) }.getOrNull()
            }

        /** Notes the device the sound plays through right now as the last exercise's.
         *  Called as a run's sound starts; written only when it names a different device,
         *  since every write asks the profile backup for a look. */
        fun recordCurrent() {
            AppScope.launch {
                val speaker = withContext(Dispatchers.IO) { AudioRouteManager.currentSpeaker() } ?: return@launch
                if (speaker == last) return@launch
                Defaults.setElement(storageKey, AppJson.encodeToJsonElement(serializer(), speaker))
            }
        }
    }
}
