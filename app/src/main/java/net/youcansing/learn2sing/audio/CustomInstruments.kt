package net.youcansing.learn2sing.audio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.upper
import net.youcansing.learn2sing.model.Instrument
import net.youcansing.learn2sing.model.UUIDSerializer
import net.youcansing.learn2sing.model.noteFrequency
import java.io.File
import java.util.Locale
import java.util.UUID

/** A sound the user uploaded to play the notes with. */
@Serializable
data class CustomInstrument(
    @Serializable(with = UUIDSerializer::class) val id: UUID = UUID.randomUUID(),
    val name: String,
    /** The file inside the Instruments directory. */
    val fileName: String,
    /** Hz of the recorded sound. */
    val baseFrequency: Double,
)

object CustomInstrumentStore {
    private const val storeKey = "customInstruments"
    const val selectionPrefix = "custom:"

    fun selectionTag(id: UUID) = selectionPrefix + id.upper

    var instruments by mutableStateOf<List<CustomInstrument>>(emptyList())
        private set

    private lateinit var directory: File

    fun init(context: Context) {
        directory = File(context.filesDir, "Instruments")
        val element = Defaults.element(storeKey) ?: return
        instruments = runCatching {
            AppJson.decodeFromJsonElement(ListSerializer(CustomInstrument.serializer()), element)
        }.getOrDefault(emptyList())
    }

    private fun save() {
        Defaults.setElement(storeKey, AppJson.encodeToJsonElement(ListSerializer(CustomInstrument.serializer()), instruments))
    }

    fun file(instrument: CustomInstrument) = File(directory, instrument.fileName)

    fun instrument(id: UUID) = instruments.firstOrNull { it.id == id }

    /** The custom instrument picked on the Instruments screen, if one is. */
    fun selected(): CustomInstrument? {
        val raw = Defaults.string(Instrument.storageKey) ?: return null
        if (!raw.startsWith(selectionPrefix)) return null
        val id = runCatching { UUID.fromString(raw.removePrefix(selectionPrefix)) }.getOrNull() ?: return null
        return instruments.firstOrNull { it.id == id }
    }

    /** Copies a picked MP3/WAV file in and lists it, named after the file, at C4. */
    fun importFile(context: Context, uri: Uri): CustomInstrument {
        val resolver = context.contentResolver
        var displayName = "Instrument"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.let { displayName = it }
        }
        val dot = displayName.lastIndexOf('.')
        val ext = if (dot > 0) displayName.substring(dot + 1).lowercase(Locale.ROOT) else "audio"
        val baseName = if (dot > 0) displayName.substring(0, dot) else displayName
        val id = UUID.randomUUID()
        val fileName = "${id.upper}.$ext"
        directory.mkdirs()
        resolver.openInputStream(uri)?.use { input ->
            File(directory, fileName).outputStream().use { input.copyTo(it) }
        } ?: throw IllegalStateException("unreadable")
        val instrument = CustomInstrument(id, baseName, fileName, noteFrequency(60.0))
        instruments = instruments + instrument
        save()
        return instrument
    }

    fun update(instrument: CustomInstrument) {
        val index = instruments.indexOfFirst { it.id == instrument.id }
        if (index < 0) return
        instruments = instruments.toMutableList().also { it[index] = instrument }
        save()
    }

    fun delete(id: UUID) {
        val instrument = instruments.firstOrNull { it.id == id } ?: return
        instruments = instruments.filter { it.id != id }
        file(instrument).delete()
        save()
        if (Defaults.string(Instrument.storageKey) == selectionTag(id)) {
            Defaults.set(Instrument.storageKey, Instrument.Piano.raw)
        }
    }

    fun deleteAll() = instruments.map { it.id }.forEach { delete(it) }
}
