package net.youcansing.learn2sing.visuals

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.PrettyJson
import net.youcansing.learn2sing.core.parseUUID
import net.youcansing.learn2sing.core.sortedKeys
import net.youcansing.learn2sing.core.upper
import net.youcansing.learn2sing.model.UUIDSerializer
import java.util.UUID

/**
 * A named set of playback-visual settings, stored as the raw values the settings screen
 * binds to — so it round-trips through the store and through JSON without loss, and a
 * template file moves between the iOS and Android apps unchanged.
 */
@Serializable
data class VisualTemplate(
    @Serializable(with = UUIDSerializer::class) val id: UUID = UUID.randomUUID(),
    val name: String,
    val noteColor: String = VisualDefaults.noteColor,
    val playingNoteColor: String = VisualDefaults.playingNoteColor,
    val noteRoundness: Double = VisualDefaults.noteRoundness,
    val verticalZoom: Double = VisualDefaults.verticalZoom,
    val horizontalZoom: Double = VisualDefaults.horizontalZoom,
    val showLines: Boolean = VisualDefaults.showLines,
    val background: String = VisualDefaults.background,
    val showKeyboard: Boolean = VisualDefaults.showKeyboard,
    val showPitches: Boolean = VisualDefaults.showPitches,
    val autoPitchNameColor: Boolean = VisualDefaults.autoPitchNameColor,
    val pitchNameColor: String = VisualDefaults.pitchNameColor,
    val textColor: String = VisualDefaults.textColor,
    val textFont: String = VisualDefaults.textFont,
    val singerSize: Double = VisualDefaults.singerSize,
    val singerInnerColor: String = VisualDefaults.singerInnerColor,
    val singerOuterColor: String = VisualDefaults.singerOuterColor,
    val singerLineColor: String = VisualDefaults.singerLineColor,
    val playheadColor: String = VisualDefaults.playheadColor,
    val playheadStyle: String = VisualDefaults.playheadStyle,
    val hideUnusedDots: Boolean = VisualDefaults.hideUnusedDots,
    val showRepetitionCounter: Boolean = VisualDefaults.showRepetitionCounter,
    val repetitionCounterPosition: String = VisualDefaults.repetitionCounterPosition,
    val showTimeline: Boolean = VisualDefaults.showTimeline,
    val timelineColor: String = VisualDefaults.timelineColor,
) {
    /** Writes this template's values into the store, which every screen reads them from. */
    fun apply() {
        val d = Defaults
        d.set(VisualKeys.noteColor, noteColor)
        d.set(VisualKeys.playingNoteColor, playingNoteColor)
        d.set(VisualKeys.noteRoundness, noteRoundness)
        d.set(VisualKeys.verticalZoom, verticalZoom)
        d.set(VisualKeys.horizontalZoom, horizontalZoom)
        d.set(VisualKeys.showLines, showLines)
        d.set(VisualKeys.background, background)
        d.set(VisualKeys.showKeyboard, showKeyboard)
        d.set(VisualKeys.showPitches, showPitches)
        d.set(VisualKeys.autoPitchNameColor, autoPitchNameColor)
        d.set(VisualKeys.pitchNameColor, pitchNameColor)
        d.set(VisualKeys.textColor, textColor)
        d.set(VisualKeys.textFont, textFont)
        d.set(VisualKeys.singerSize, singerSize)
        d.set(VisualKeys.singerInnerColor, singerInnerColor)
        d.set(VisualKeys.singerOuterColor, singerOuterColor)
        d.set(VisualKeys.singerLineColor, singerLineColor)
        d.set(VisualKeys.playheadColor, playheadColor)
        d.set(VisualKeys.playheadStyle, playheadStyle)
        d.set(VisualKeys.hideUnusedDots, hideUnusedDots)
        d.set(VisualKeys.showRepetitionCounter, showRepetitionCounter)
        d.set(VisualKeys.repetitionCounterPosition, repetitionCounterPosition)
        d.set(VisualKeys.showTimeline, showTimeline)
        d.set(VisualKeys.timelineColor, timelineColor)
    }

    /** This template's look as the scene renderer takes it. */
    val settings: VisualSettings
        get() = VisualSettings(
            noteColor = colorFromHex(noteColor),
            playingNoteColor = colorFromHex(playingNoteColor),
            noteRoundness = noteRoundness,
            verticalZoom = verticalZoom,
            horizontalZoom = horizontalZoom,
            showHorizontalLines = showLines,
            backgroundColor = colorFromHex(background),
            showKeyboard = showKeyboard,
            showPitches = showPitches,
            autoPitchNameColor = autoPitchNameColor,
            pitchNameColor = colorFromHex(pitchNameColor),
            textColor = colorFromHex(textColor),
            textFont = PlaybackFont.from(textFont),
            singerSize = singerSize,
            singerInnerColor = colorFromHex(singerInnerColor),
            singerOuterColor = colorFromHex(singerOuterColor),
            singerLineColor = colorFromHex(singerLineColor),
            playheadColor = colorFromHex(playheadColor),
            playheadStyle = PlayheadStyle.from(playheadStyle),
            hideUnusedDots = hideUnusedDots,
            showRepetitionCounter = showRepetitionCounter,
            repetitionCounterPosition = RepetitionCounterPosition.from(repetitionCounterPosition),
            showTimeline = showTimeline,
            timelineColor = colorFromHex(timelineColor),
        )

    /** Whether this template holds what is on screen right now. */
    val matchesCurrent: Boolean get() = capturingCurrent(name).copy(id = id) == this

    /** Whether `other` holds exactly the same settings, whatever it is called. */
    fun hasSameValues(other: VisualTemplate): Boolean = other.copy(id = id, name = name) == this

    fun jsonData(): String = PrettyJson.encodeToString(
        kotlinx.serialization.json.JsonElement.serializer(),
        sortedKeys(AppJson.encodeToJsonElement(serializer(), this)))

    companion object {
        fun capturingCurrent(name: String): VisualTemplate {
            val d = Defaults
            fun str(k: String, def: String) = d.string(k) ?: def
            fun dbl(k: String, def: Double) = d.double(k) ?: def
            fun bool(k: String, def: Boolean) = d.bool(k) ?: def
            return VisualTemplate(
                name = name,
                noteColor = str(VisualKeys.noteColor, VisualDefaults.noteColor),
                playingNoteColor = str(VisualKeys.playingNoteColor, VisualDefaults.playingNoteColor),
                noteRoundness = dbl(VisualKeys.noteRoundness, VisualDefaults.noteRoundness),
                verticalZoom = dbl(VisualKeys.verticalZoom, VisualDefaults.verticalZoom),
                horizontalZoom = dbl(VisualKeys.horizontalZoom, VisualDefaults.horizontalZoom),
                showLines = bool(VisualKeys.showLines, VisualDefaults.showLines),
                background = str(VisualKeys.background, VisualDefaults.background),
                showKeyboard = bool(VisualKeys.showKeyboard, VisualDefaults.showKeyboard),
                showPitches = bool(VisualKeys.showPitches, VisualDefaults.showPitches),
                autoPitchNameColor = bool(VisualKeys.autoPitchNameColor, VisualDefaults.autoPitchNameColor),
                pitchNameColor = str(VisualKeys.pitchNameColor, VisualDefaults.pitchNameColor),
                textColor = str(VisualKeys.textColor, VisualDefaults.textColor),
                textFont = str(VisualKeys.textFont, VisualDefaults.textFont),
                singerSize = dbl(VisualKeys.singerSize, VisualDefaults.singerSize),
                singerInnerColor = str(VisualKeys.singerInnerColor, VisualDefaults.singerInnerColor),
                singerOuterColor = str(VisualKeys.singerOuterColor, VisualDefaults.singerOuterColor),
                singerLineColor = str(VisualKeys.singerLineColor, VisualDefaults.singerLineColor),
                playheadColor = str(VisualKeys.playheadColor, VisualDefaults.playheadColor),
                playheadStyle = str(VisualKeys.playheadStyle, VisualDefaults.playheadStyle),
                hideUnusedDots = bool(VisualKeys.hideUnusedDots, VisualDefaults.hideUnusedDots),
                showRepetitionCounter = bool(VisualKeys.showRepetitionCounter, VisualDefaults.showRepetitionCounter),
                repetitionCounterPosition = str(VisualKeys.repetitionCounterPosition, VisualDefaults.repetitionCounterPosition),
                showTimeline = bool(VisualKeys.showTimeline, VisualDefaults.showTimeline),
                timelineColor = str(VisualKeys.timelineColor, VisualDefaults.timelineColor),
            )
        }

        fun decode(text: String): VisualTemplate? =
            runCatching { AppJson.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/**
 * The user's saved visual templates and which one is selected (while one is, every change
 * on the visuals screen is written back into it). The iOS VisualTemplateStore, with the
 * app's own looks seeded from the bundle under ids pinned here.
 */
object VisualTemplateStore {
    private const val storageKey = "vis_templates"
    private const val seededIDsKey = "vis_seededBundledTemplates"
    private const val legacySeededKey = "didSeedBundledVisualTemplates"
    private const val asShippedKey = "vis_bundledAsShipped"
    const val selectionKey = "vis_selectedTemplate"

    private lateinit var context: Context
    private val listSerializer = ListSerializer(VisualTemplate.serializer())

    /** Every look the app has shipped under its bundled ids before the current one: a copy
     *  still holding one of them was never touched, and is brought up to date. */
    private val supersededBundled: List<VisualTemplate> by lazy {
        runCatching {
            val text = context.assets.open("bundled/SupersededPlaybackTemplates.json").bufferedReader().use { it.readText() }
            AppJson.decodeFromString(listSerializer, text)
        }.getOrDefault(emptyList())
    }

    var templates by mutableStateOf<List<VisualTemplate>>(emptyList())
        private set
    var selectedID by mutableStateOf<UUID?>(null)
        private set

    private val darkID = UUID.fromString("28C54FBC-F67E-4664-939A-5A58E1568775")
    private val lightID = UUID.fromString("7C8FE5CA-4357-4229-96BF-943DBB39CCAE")
    private val additionalBundled = listOf(
        "Piano Roll - dark" to UUID.fromString("DEBEB055-DDA4-4BB1-B795-1705C138140F"),
        "Sunset - dark" to UUID.fromString("385CFD8B-1EC5-4A31-B178-E3DBDA742E18"),
        "Terminal - dark" to UUID.fromString("4E54CB54-28B2-46D1-A78F-F87789B74C6F"),
        "Paper - light" to UUID.fromString("8934687D-2982-42BC-A9DE-08D01AA51ABD"),
    )
    private val legacyBundledIDs = listOf(
        UUID.fromString("7CDFBFB2-F341-4BBD-A115-B32CA3D0E910") to true,
        UUID.fromString("496CC35D-8851-45AF-9350-BF13C968F1EA") to true,
        UUID.fromString("C99A6176-3CDA-4459-8D15-D8942AAE9756") to true,
        UUID.fromString("55FE33D2-ACA5-4330-8826-1EB6579ACE1B") to true,
        UUID.fromString("8B0FEFFB-A0C8-448F-8A6A-7552A0542D01") to false,
    )

    fun init(context: Context) {
        this.context = context.applicationContext
        templates = Defaults.element(storageKey)?.let {
            runCatching { AppJson.decodeFromJsonElement(listSerializer, it) }.getOrNull()
        } ?: emptyList()
        parseUUID(Defaults.string(selectionKey))?.let { id -> if (templates.any { it.id == id }) selectedID = id }
        migrateLegacyBundledIDs()
        seedBundledIfNeeded()
        refreshBundledTemplates()
    }

    val selected: VisualTemplate? get() = templates.firstOrNull { it.id == selectedID }

    val currentSettingsAreSaved: Boolean get() = selectedID != null || templates.any { it.matchesCurrent }

    sealed class AppearanceChange {
        data object Apply : AppearanceChange()
        data object AskReplacingCurrent : AppearanceChange()
        data class AskLeavingSelected(val name: String) : AppearanceChange()
    }

    fun appearanceChange(oldDark: Boolean, newDark: Boolean): AppearanceChange {
        val selected = selected
        if (selected != null) {
            if (isBundled(selected.id)) return AppearanceChange.Apply
            val standards = listOfNotNull(standard(newDark), standard(oldDark))
            if (standards.any { selected.hasSameValues(it) }) return AppearanceChange.Apply
            return AppearanceChange.AskLeavingSelected(selected.name)
        }
        return if (templates.any { it.matchesCurrent }) AppearanceChange.Apply else AppearanceChange.AskReplacingCurrent
    }

    val stored: List<VisualTemplate>
        get() = Defaults.element(storageKey)?.let {
            runCatching { AppJson.decodeFromJsonElement(listSerializer, it) }.getOrNull()
        } ?: emptyList()

    fun restore(restored: List<VisualTemplate>, selectedID: UUID?) {
        templates = restored
        this.selectedID = selectedID
        migrateLegacyBundledIDs()
        addMissingBundledTemplates()
        refreshBundledTemplates()
        persist()
        this.selectedID = if (templates.any { it.id == this.selectedID }) this.selectedID else null
        persistSelection()
    }

    fun bundledID(dark: Boolean): UUID = if (dark) darkID else lightID

    fun isBundled(id: UUID): Boolean = id == darkID || id == lightID

    fun bundledTemplate(dark: Boolean): VisualTemplate? =
        bundledTemplate(if (dark) "Simplest - dark" else "Simplest - light", bundledID(dark))

    private fun bundledTemplate(name: String, id: UUID): VisualTemplate? = runCatching {
        val text = context.assets.open("bundled/visuals/$name.json").bufferedReader().use { it.readText() }
        VisualTemplate.decode(text)!!.copy(id = id)
    }.getOrNull()

    val bundledTemplates: List<VisualTemplate>
        get() = listOfNotNull(bundledTemplate(true), bundledTemplate(false)) +
            additionalBundled.mapNotNull { bundledTemplate(it.first, it.second) }

    private fun seedBundledIfNeeded() {
        val seededIDs = (Defaults.stringList(seededIDsKey) ?: emptyList()).toMutableSet()
        if (seededIDs.isEmpty() && Defaults.bool(legacySeededKey) == true) seededIDs += darkID.upper
        val isFreshInstall = seededIDs.isEmpty()
        val missing = bundledTemplates.filter { it.id.upper !in seededIDs }
        if (missing.isEmpty()) return
        val unseeded = missing.filter { bundled -> templates.none { it.id == bundled.id } }
        if (unseeded.isNotEmpty()) {
            templates = templates + unseeded
            persist()
        }
        Defaults.setStringList(seededIDsKey, (seededIDs + missing.map { it.id.upper }).sorted())
        if (isFreshInstall) applyStandard(AppTheme.currentIsDark)
    }

    private fun migrateLegacyBundledIDs() {
        var seededIDs = Defaults.stringList(seededIDsKey)?.toMutableSet()
        var seedingChanged = false
        var listChanged = false
        for ((legacyID, dark) in legacyBundledIDs) {
            val currentID = bundledID(dark)
            val ids = seededIDs
            if (ids != null && ids.remove(legacyID.upper)) {
                ids += currentID.upper
                seededIDs = ids
                seedingChanged = true
            }
            val legacyIndex = templates.indexOfFirst { it.id == legacyID }
            if (legacyIndex < 0) continue
            val list = templates.toMutableList()
            val legacy = list.removeAt(legacyIndex).copy(id = currentID)
            val currentIndex = list.indexOfFirst { it.id == currentID }
            if (currentIndex >= 0) {
                if (selectedID == legacyID) list[currentIndex] = legacy
            } else list.add(legacyIndex, legacy)
            templates = list
            if (selectedID == legacyID) {
                selectedID = currentID
                persistSelection()
            }
            listChanged = true
        }
        if (listChanged) persist()
        if (seedingChanged) seededIDs?.let { Defaults.setStringList(seededIDsKey, it.sorted()) }
    }

    private fun refreshBundledTemplates() {
        val shipped = bundledTemplates
        val asShipped = Defaults.element(asShippedKey)?.let {
            runCatching { AppJson.decodeFromJsonElement(listSerializer, it) }.getOrNull()
        }?.associateBy { it.id } ?: emptyMap()
        var changed = false
        var onScreen: VisualTemplate? = null
        val list = templates.toMutableList()
        for (template in shipped) {
            val index = list.indexOfFirst { it.id == template.id }
            if (index < 0 || list[index] == template) continue
            val copy = list[index]
            if (copy == asShipped[template.id] || supersededBundled.contains(copy)) {
                list[index] = template
                // The look on screen came from this copy: it moves with it.
                if ((selectedID == null || selectedID == template.id) && copy.matchesCurrent) onScreen = template
            } else if (copy.name != template.name) {
                list[index] = copy.copy(name = template.name)
            } else continue
            changed = true
        }
        if (changed) {
            templates = list
            persist()
        }
        onScreen?.apply()
        val encoded = AppJson.encodeToJsonElement(listSerializer, shipped)
        if (encoded != Defaults.element(asShippedKey)) Defaults.setElement(asShippedKey, encoded)
    }

    private fun addMissingBundledTemplates() {
        for (bundled in bundledTemplates) {
            if (templates.none { it.id == bundled.id }) templates = templates + bundled
        }
    }

    fun select(template: VisualTemplate) {
        selectedID = template.id
        persistSelection()
        template.apply()
    }

    fun deselect() {
        selectedID = null
        persistSelection()
    }

    fun syncSelectedWithCurrent() {
        val id = selectedID ?: return
        val index = templates.indexOfFirst { it.id == id }
        if (index < 0) return
        val updated = VisualTemplate.capturingCurrent(templates[index].name).copy(id = id)
        if (updated == templates[index]) return
        templates = templates.toMutableList().also { it[index] = updated }
        persist()
    }

    fun add(template: VisualTemplate) {
        templates = templates + template
        persist()
        select(template)
    }

    fun remove(id: UUID) {
        templates = templates.filter { it.id != id }
        persist()
        if (selectedID == id) {
            selectedID = null
            persistSelection()
        }
    }

    fun addImported(template: VisualTemplate): VisualTemplate {
        val copy = template.copy(id = UUID.randomUUID())
        templates = templates + copy
        persist()
        return copy
    }

    fun standard(dark: Boolean): VisualTemplate? {
        val bundled = bundledTemplate(dark) ?: return null
        return templates.firstOrNull { it.id == bundled.id } ?: bundled
    }

    fun applyStandard(dark: Boolean) {
        val bundled = bundledTemplate(dark) ?: return
        templates.firstOrNull { it.id == bundled.id }?.let {
            applyWithoutSelecting(it)
            return
        }
        templates = templates + bundled
        persist()
        applyWithoutSelecting(bundled)
    }

    private fun applyWithoutSelecting(template: VisualTemplate) {
        deselect()
        template.apply()
    }

    fun resetToBundled() {
        templates = bundledTemplates
        persist()
        Defaults.setStringList(seededIDsKey, templates.map { it.id.upper }.sorted())
        applyStandard(AppTheme.currentIsDark)
    }

    /** Puts the templates and the look back the way a first launch leaves them. */
    fun resetToFirstLaunch() {
        deselect()
        for (key in listOf(storageKey, seededIDsKey, legacySeededKey, asShippedKey) + VisualKeys.all) {
            Defaults.remove(key)
        }
        templates = emptyList()
        migrateLegacyBundledIDs()
        seedBundledIfNeeded()
        refreshBundledTemplates()
    }

    private fun persist() {
        Defaults.setElement(storageKey, AppJson.encodeToJsonElement(listSerializer, templates))
    }

    private fun persistSelection() {
        val id = selectedID
        if (id != null) Defaults.set(selectionKey, id.upper) else Defaults.remove(selectionKey)
    }
}
