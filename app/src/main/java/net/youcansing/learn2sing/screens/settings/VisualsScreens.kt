package net.youcansing.learn2sing.screens.settings

import net.youcansing.learn2sing.screens.playback.PlaybackTimelineMark
import net.youcansing.learn2sing.screens.playback.PlaybackTimeline
import net.youcansing.learn2sing.visuals.hexStringWithAlpha
import net.youcansing.learn2sing.visuals.colorFromHex
import net.youcansing.learn2sing.ui.PercentSliderRow
import net.youcansing.learn2sing.model.TextLimit
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.boolPref
import net.youcansing.learn2sing.core.doublePref
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.RepeatLayout
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.midiTextBeat
import net.youcansing.learn2sing.screens.playback.SceneLayout
import net.youcansing.learn2sing.screens.playback.ScenePaints
import net.youcansing.learn2sing.screens.playback.collapsingPreviewCrop
import net.youcansing.learn2sing.screens.playback.drawPlaybackScene
import net.youcansing.learn2sing.settings.OrientationLock
import net.youcansing.learn2sing.ui.ButtonRow
import net.youcansing.learn2sing.ui.ChoiceDialog
import net.youcansing.learn2sing.ui.ColorPickerRow
import net.youcansing.learn2sing.ui.Form
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.MessageDialog
import net.youcansing.learn2sing.ui.PickerRow
import net.youcansing.learn2sing.ui.SliderRow
import net.youcansing.learn2sing.ui.TextInputDialog
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToggleRow
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.visuals.AppTheme
import net.youcansing.learn2sing.visuals.MenuVisualDefaults
import net.youcansing.learn2sing.visuals.MenuVisualKeys
import net.youcansing.learn2sing.visuals.PlaybackFont
import net.youcansing.learn2sing.visuals.PlayheadStyle
import net.youcansing.learn2sing.visuals.RepetitionCounterPosition
import net.youcansing.learn2sing.visuals.SystemAppearance
import net.youcansing.learn2sing.visuals.VisualDefaults
import net.youcansing.learn2sing.visuals.VisualKeys
import net.youcansing.learn2sing.visuals.VisualSettings
import net.youcansing.learn2sing.visuals.VisualTemplate
import net.youcansing.learn2sing.visuals.VisualTemplateName
import net.youcansing.learn2sing.visuals.VisualTemplateStore
import net.youcansing.learn2sing.visuals.playbackBeatWidth
import net.youcansing.learn2sing.visuals.playbackKeyboardWidth
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Composable
fun VisualsHubScreen() {
    var themeRaw by stringPref(AppTheme.storageKey, AppTheme.System.raw)
    var orientationRaw by stringPref(OrientationLock.storageKey, OrientationLock.None.raw)
    var pendingSwitch by remember { mutableStateOf<Pair<Boolean, String?>?>(null) }

    fun handleThemeChange(old: String, new: String) {
        val oldDark = AppTheme.from(old).forcesDark ?: SystemAppearance.isDark
        val newDark = AppTheme.from(new).forcesDark ?: SystemAppearance.isDark
        if (oldDark == newDark) return
        when (val change = VisualTemplateStore.appearanceChange(oldDark, newDark)) {
            VisualTemplateStore.AppearanceChange.Apply -> VisualTemplateStore.applyStandard(newDark)
            VisualTemplateStore.AppearanceChange.AskReplacingCurrent -> pendingSwitch = newDark to null
            is VisualTemplateStore.AppearanceChange.AskLeavingSelected -> pendingSwitch = newDark to change.name
        }
    }

    SettingsForm(SettingsScreenID.Visuals) {
        section {
            row("visuals.theme") {
                PickerRow(L("Theme"), AppTheme.entries, AppTheme.from(themeRaw), { L(it.raw) }, { theme ->
                    val old = themeRaw
                    themeRaw = theme.raw
                    handleThemeChange(old, theme.raw)
                }, help = SettingsCatalog.help("visuals.theme"))
            }
        }
        section(L("Orientation"), key = "section.visuals.orientation") {
            row("visuals.orientation") {
                PickerRow(L("Lock orientation"), OrientationLock.entries, OrientationLock.from(orientationRaw) ?: OrientationLock.None,
                    { it.label }, {
                        orientationRaw = it.raw
                        OrientationLock.applyCurrent()
                        // Whoever picks a lock here knows where it is, so the first turn
                        // into landscape has nothing left to ask them.
                        net.youcansing.learn2sing.screens.OrientationNotice.markAnswered()
                    }, help = SettingsCatalog.help("visuals.orientation"))
            }
        }
        section {
            hubRow("visuals.menus", L("Menus"), Icons.AutoMirrored.Filled.ViewList) { SettingsTab.push(SettingsScreenID.Menus) }
            hubRow("visuals.playback", L("Playback"), Icons.Filled.Slideshow) { SettingsTab.push(SettingsScreenID.Playback) }
        }
    }

    pendingSwitch?.let { (dark, name) ->
        val message = if (name != null) {
            val localized = VisualTemplateName.localized(name)
            if (dark) L("Do you also want to switch the playback screen to the standard dark look? “%s” keeps your customizations either way — select it again any time to come back to them.", localized)
            else L("Do you also want to switch the playback screen to the standard light look? “%s” keeps your customizations either way — select it again any time to come back to them.", localized)
        } else if (dark) L("Do you also want to switch the playback screen to the standard dark look? Your customizations will be replaced.")
        else L("Do you also want to switch the playback screen to the standard light look? Your customizations will be replaced.")
        ChoiceDialog(L("Playback Screen"), message, listOf(L("Switch") to { VisualTemplateStore.applyStandard(dark) }),
            onDismiss = { pendingSwitch = null }, cancelLabel = L("Keep Current"))
    }
}

@Composable
fun MenusVisualsScreen() {
    var color by stringPref(MenuVisualKeys.exercisePreviewColor, MenuVisualDefaults.exercisePreviewColor)
    SettingsForm(SettingsScreenID.Menus) {
        section(L("Exercise Lists"), key = "section.menus.exerciseLists") {
            row("menus.previewColor") {
                ColorPickerRow(L("Exercise preview color"), color, { color = it }, help = SettingsCatalog.help("menus.previewColor"))
            }
        }
    }
}

private val demoPattern = listOf(60 to 0.0, 64 to 1.0, 67 to 2.0)
private const val demoRepeatSpan = 4.0
private const val demoRepeatCount = 200
private val demoRepeatLayout = RepeatLayout.of(demoRepeatSpan, demoRepeatCount)
private val demoNotes: List<MIDINote> = (0 until demoRepeatCount).flatMap { k ->
    demoPattern.map { (pitch, beat) -> MIDINote(pitch = pitch, beat = k * demoRepeatSpan + beat, length = 0.9) }
}
private const val demoTextPitch = 70
private val demoTexts: List<MIDIText> by lazy {
    (0 until 200).map { MIDIText(text = "La", pitch = demoTextPitch, beat = midiTextBeat("La", it * 4 + 0.45)) }
}
private const val demoCenter = (60 + 67) / 2.0
private fun demoSingerPitch(beat: Double) = demoCenter + 2.5 * sin(beat * 1.6)

@Composable
fun PlaybackVisualsScreen() {
    val context = LocalContext.current
    var noteColor by stringPref(VisualKeys.noteColor, VisualDefaults.noteColor)
    var playingNoteColor by stringPref(VisualKeys.playingNoteColor, VisualDefaults.playingNoteColor)
    var noteRoundness by doublePref(VisualKeys.noteRoundness, VisualDefaults.noteRoundness)
    var verticalZoom by doublePref(VisualKeys.verticalZoom, VisualDefaults.verticalZoom)
    var horizontalZoom by doublePref(VisualKeys.horizontalZoom, VisualDefaults.horizontalZoom)
    var showLines by boolPref(VisualKeys.showLines, VisualDefaults.showLines)
    var background by stringPref(VisualKeys.background, VisualDefaults.background)
    var showKeyboard by boolPref(VisualKeys.showKeyboard, VisualDefaults.showKeyboard)
    var showPitches by boolPref(VisualKeys.showPitches, VisualDefaults.showPitches)
    var autoPitchNameColor by boolPref(VisualKeys.autoPitchNameColor, VisualDefaults.autoPitchNameColor)
    var pitchNameColor by stringPref(VisualKeys.pitchNameColor, VisualDefaults.pitchNameColor)
    var textColor by stringPref(VisualKeys.textColor, VisualDefaults.textColor)
    var textFont by stringPref(VisualKeys.textFont, VisualDefaults.textFont)
    var singerSize by doublePref(VisualKeys.singerSize, VisualDefaults.singerSize)
    var singerInnerColor by stringPref(VisualKeys.singerInnerColor, VisualDefaults.singerInnerColor)
    var singerOuterColor by stringPref(VisualKeys.singerOuterColor, VisualDefaults.singerOuterColor)
    var singerLineColor by stringPref(VisualKeys.singerLineColor, VisualDefaults.singerLineColor)
    var playheadColor by stringPref(VisualKeys.playheadColor, VisualDefaults.playheadColor)
    var playheadStyle by stringPref(VisualKeys.playheadStyle, VisualDefaults.playheadStyle)
    var hideUnusedDots by boolPref(VisualKeys.hideUnusedDots, VisualDefaults.hideUnusedDots)
    var showRepetitionCounter by boolPref(VisualKeys.showRepetitionCounter, VisualDefaults.showRepetitionCounter)
    var repetitionPosition by stringPref(VisualKeys.repetitionCounterPosition, VisualDefaults.repetitionCounterPosition)
    var showTimeline by boolPref(VisualKeys.showTimeline, VisualDefaults.showTimeline)
    var timelineColor by stringPref(VisualKeys.timelineColor, VisualDefaults.timelineColor)

    var naming by remember { mutableStateOf(false) }
    var selectAfterSaving by remember { mutableStateOf<VisualTemplate?>(null) }
    var templateToSelect by remember { mutableStateOf<VisualTemplate?>(null) }
    var templateAlert by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf<String?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val data = pendingExport
        pendingExport = null
        if (uri == null || data == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(data.toByteArray()) } }
            .onFailure { templateAlert = L("Export failed: %s", it.localizedMessage ?: "") }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        val template = text?.let { VisualTemplate.decode(it) }
        if (template == null) templateAlert = L("That file isn't a valid visual template.")
        else VisualTemplateStore.select(VisualTemplateStore.addImported(template))
    }

    // Every change here is written into the selected template, as on iOS.
    LaunchedEffect(noteColor, playingNoteColor, noteRoundness, verticalZoom, horizontalZoom, showLines,
        background, showKeyboard, showPitches, autoPitchNameColor, pitchNameColor, textColor, textFont, singerSize,
        singerInnerColor, singerOuterColor, singerLineColor, playheadColor, playheadStyle, hideUnusedDots,
        showRepetitionCounter, repetitionPosition, showTimeline, timelineColor) {
        VisualTemplateStore.syncSelectedWithCurrent()
    }

    fun tap(template: VisualTemplate) {
        when {
            VisualTemplateStore.selectedID == template.id -> VisualTemplateStore.deselect()
            VisualTemplateStore.currentSettingsAreSaved -> VisualTemplateStore.select(template)
            else -> templateToSelect = template
        }
    }

    val listState = rememberLazyListState()
    val settings = VisualSettings.current
    val scrollOffset by remember {
        derivedStateOf { if (listState.firstVisibleItemIndex > 0) 1e6f else listState.firstVisibleItemScrollOffset.toFloat() }
    }
    val keyIndex = remember { HashMap<Any, Int>() }
    RevealPendingSetting(SettingsScreenID.Playback, listState, keyIndex)
    var searchText by rememberSaveable { mutableStateOf("") }
    val query = searchText.trim()

    net.youcansing.learn2sing.ui.Screen(title = L("Playback")) { padding ->
        // The search field sits above the pinned preview, where iOS keeps it in the navigation bar.
        Column(Modifier.fillMaxSize().background(palette.groupedBackground).padding(top = padding.calculateTopPadding())) {
            SettingsSearchField(searchText, { searchText = it }, L("Search %s", SettingsScreenID.Playback.title))
            if (query.isNotEmpty()) {
                Form { settingsSearchResults(query, SettingsScreenID.Playback) { searchText = "" } }
            } else BoxWithConstraints(Modifier.fillMaxSize()) {
                val previewWidth = maxWidth - 40.dp
                Form(state = listState, contentPadding = PaddingValues(top = previewWidth + 12.dp), keyIndex = keyIndex) {
                    section(L("Notes"), key = "section.playback.notes") {
                        row("playback.noteColor") { ColorPickerRow(L("Note color"), noteColor, { noteColor = it }, help = SettingsCatalog.help("playback.noteColor")) }
                        row("playback.playingNoteColor") { ColorPickerRow(L("Playing note color"), playingNoteColor, { playingNoteColor = it }, help = SettingsCatalog.help("playback.playingNoteColor")) }
                        row("playback.noteRoundness") {
                            PercentSliderRow(L("Note roundness"), noteRoundness, { noteRoundness = it }, 0.0..1.0, help = SettingsCatalog.help("playback.noteRoundness"))
                        }
                    }
                    section(L("Zoom & Position"), key = "section.playback.zoom") {
                        row("playback.verticalZoom") {
                            PercentSliderRow(L("Vertical zoom"), verticalZoom, { verticalZoom = it }, 0.5..3.0, help = SettingsCatalog.help("playback.verticalZoom"))
                        }
                        row("playback.horizontalZoom") {
                            PercentSliderRow(L("Horizontal zoom"), horizontalZoom, { horizontalZoom = it }, 0.4..3.0, help = SettingsCatalog.help("playback.horizontalZoom"))
                        }
                    }
                    section(L("Background"), key = "section.playback.background") {
                        row("playback.showLines") { ToggleRow(L("Show horizontal lines"), showLines, { showLines = it }, help = SettingsCatalog.help("playback.showLines")) }
                        if (!showLines) row("playback.background") { ColorPickerRow(L("Background color"), background, { background = it }, help = SettingsCatalog.help("playback.background")) }
                        row("playback.showKeyboard") { ToggleRow(L("Show keyboard"), showKeyboard, { showKeyboard = it }, help = SettingsCatalog.help("playback.showKeyboard")) }
                        row("playback.showPitches") { ToggleRow(L("Show pitches"), showPitches, { showPitches = it }, help = SettingsCatalog.help("playback.showPitches")) }
                        if (showPitches) {
                            row("playback.autoPitchNameColor") { ToggleRow(L("Automatic pitch name color"), autoPitchNameColor, { autoPitchNameColor = it }, help = SettingsCatalog.help("playback.autoPitchNameColor")) }
                            if (!autoPitchNameColor) row("playback.pitchNameColor") {
                                ColorPickerRow(L("Pitch name color"), pitchNameColor, { pitchNameColor = it }, supportsOpacity = true, help = SettingsCatalog.help("playback.pitchNameColor"))
                            }
                        }
                    }
                    section(L("Text"), key = "section.playback.text") {
                        row("playback.textColor") { ColorPickerRow(L("Text color"), textColor, { textColor = it }, help = SettingsCatalog.help("playback.textColor")) }
                        row("playback.textFont") {
                            PickerRow(L("Text font"), PlaybackFont.entries, PlaybackFont.from(textFont), { L(it.raw) }, { textFont = it.raw }, help = SettingsCatalog.help("playback.textFont"))
                        }
                    }
                    section(L("Singing Indicator"), key = "section.playback.singer") {
                        row("playback.singerSize") { PercentSliderRow(L("Size"), singerSize, { singerSize = it }, 0.5..3.0, help = SettingsCatalog.help("playback.singerSize")) }
                        row("playback.singerInner") { ColorPickerRow(L("Inner color"), singerInnerColor, { singerInnerColor = it }, supportsOpacity = true, help = SettingsCatalog.help("playback.singerInner")) }
                        row("playback.singerOuter") { ColorPickerRow(L("Outer color"), singerOuterColor, { singerOuterColor = it }, supportsOpacity = true, help = SettingsCatalog.help("playback.singerOuter")) }
                        row("playback.singerLine") { ColorPickerRow(L("Line color"), singerLineColor, { singerLineColor = it }, supportsOpacity = true, help = SettingsCatalog.help("playback.singerLine")) }
                    }
                    section(L("Vertical Line"), key = "section.playback.verticalLine") {
                        row("playback.playheadColor") { ColorPickerRow(L("Color"), playheadColor, { playheadColor = it }, supportsOpacity = true, help = SettingsCatalog.help("playback.playheadColor")) }
                        row("playback.playheadStyle") {
                            PickerRow(L("Style"), PlayheadStyle.entries, PlayheadStyle.from(playheadStyle), { L(it.raw) }, { playheadStyle = it.raw }, help = SettingsCatalog.help("playback.playheadStyle"))
                        }
                        if (playheadStyle == PlayheadStyle.Dots.raw) row("playback.hideUnusedDots") {
                            ToggleRow(L("Hide dots in unused pitches"), hideUnusedDots, { hideUnusedDots = it }, help = SettingsCatalog.help("playback.hideUnusedDots"))
                        }
                    }
                    section(L("Repetitions"), key = "section.playback.repetitions") {
                        row("playback.showRepetitions") { ToggleRow(L("Show repetition counter"), showRepetitionCounter, { showRepetitionCounter = it }, help = SettingsCatalog.help("playback.showRepetitions")) }
                        if (showRepetitionCounter) row("playback.repetitionPosition") {
                            PickerRow(L("Position"), RepetitionCounterPosition.entries, RepetitionCounterPosition.from(repetitionPosition), { L(it.raw) },
                                { repetitionPosition = it.raw }, help = SettingsCatalog.help("playback.repetitionPosition"))
                        }
                    }
                    section(L("Screen"), key = "section.playback.screen") {
                        row("playback.showTimeline") {
                            // Switching it on gives the timeline the note colour of that moment,
                            // so it starts out matching the notes. In the switch rather than on any
                            // change to the setting, as a template brings its own colour with it.
                            ToggleRow(L("Timeline"), showTimeline, { isOn ->
                                if (isOn && !showTimeline) timelineColor = colorFromHex(noteColor).hexStringWithAlpha()
                                showTimeline = isOn
                            }, help = SettingsCatalog.help("playback.showTimeline"))
                        }
                        if (showTimeline) row("playback.timelineColor") {
                            ColorPickerRow(L("Timeline color"), timelineColor, { timelineColor = it }, supportsOpacity = true,
                                help = SettingsCatalog.help("playback.timelineColor"))
                        }
                    }
                    section(L("Templates"), key = "section.playback.templates") {
                        VisualTemplateStore.templates.forEach { template ->
                            row(template.id) {
                                net.youcansing.learn2sing.ui.SwipeActionRow(onAction = { VisualTemplateStore.remove(template.id) }) {
                                    FormRow(onClick = { tap(template) },
                                        help = L("Tap a template to switch to it, or tap the selected one to deselect it. Swipe left to delete it.")) {
                                        Text(VisualTemplateName.localized(template.name), style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                                        if (VisualTemplateStore.selectedID == template.id) Icon(Icons.Filled.Check, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        row("playback.saveTemplate") {
                            ButtonRow(L("Save Current as Template"), {
                                selectAfterSaving = null
                                naming = true
                            }, icon = Icons.Filled.Add, help = SettingsCatalog.help("playback.saveTemplate"))
                        }
                    }
                    section {
                        row("playback.exportTemplate") {
                            ButtonRow(L("Export Template"), {
                                val selected = VisualTemplateStore.selected
                                val name = selected?.name ?: "Custom"
                                var template = VisualTemplate.capturingCurrent(name)
                                if (selected != null) template = template.copy(id = selected.id)
                                pendingExport = template.jsonData()
                                exporter.launch("$name.json")
                            }, icon = Icons.Filled.Upload, help = SettingsCatalog.help("playback.exportTemplate"))
                        }
                        row("playback.importTemplate") {
                            ButtonRow(L("Import Template"), { importer.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                icon = Icons.Filled.Download, help = SettingsCatalog.help("playback.importTemplate"))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().background(palette.groupedBackground)) {
                    VisualsPreview(settings, previewWidth, scrollOffset)
                }
            }
        }
    }

    if (naming) {
        TextInputDialog(L("New Template"), L("Save the current visual settings as a template."), placeholder = L("Name"),
            confirmLabel = L("Save"), limit = TextLimit.templateName, onConfirm = { name ->
                val pending = selectAfterSaving
                selectAfterSaving = null
                if (name.isNotBlank()) {
                    VisualTemplateStore.add(VisualTemplate.capturingCurrent(name.trim()))
                    pending?.let { VisualTemplateStore.select(it) }
                }
            }, onDismiss = { naming = false })
    }
    templateToSelect?.let { template ->
        ChoiceDialog(L("Replace Current Settings?"), L("Your current visual settings aren't saved in any template. Selecting this one replaces them."),
            listOf(
                L("Save Current as Template") to { selectAfterSaving = template; naming = true },
                L("Select Anyway") to { VisualTemplateStore.select(template) },
            ), onDismiss = { templateToSelect = null }, destructiveIndex = 1)
    }
    templateAlert?.let { MessageDialog(L("Templates"), it, onDismiss = { templateAlert = null }) }
}

/** A live sample of the playback screen, collapsing as the settings below scroll up. */
@Composable
private fun VisualsPreview(settings: VisualSettings, width: androidx.compose.ui.unit.Dp, scrollOffset: Float) {
    val density = LocalDensity.current
    val d = density.density
    val paints = remember(d, settings.textFont) { ScenePaints(d, settings.textFont) }
    val widthPx = with(density) { width.toPx() }
    val fullHeight = widthPx
    val rowH = (fullHeight / (hiPitch - loPitch + 1) * settings.verticalZoom).toFloat()
    val centerPitch = demoCenter
    fun y(pitch: Double) = (fullHeight / 2 - (pitch - centerPitch) * rowH).toFloat()
    // The row one below the lowest, with the timeline's room under that while it is on,
    // so the collapsed preview doesn't draw it over the lowest notes.
    val lowest = y(60 - 1.5) + if (settings.showTimeline) PlaybackTimeline.footprint * d else 0f
    val (cropTop, cropBottom) = collapsingPreviewCrop(fullHeight, y(demoTextPitch + 1.5), lowest, scrollOffset, 44 * d)
    var frame by remember { mutableLongStateOf(0L) }
    val start = remember { System.nanoTime() }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it } }
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
        .explain(L("A live sample of the playback screen. Everything you change below shows up here right away."))) {
        Box(
            Modifier
                .size(width, with(density) { (fullHeight - cropTop - cropBottom).toDp() })
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
        ) {
            Canvas(Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints.fixed(widthPx.toInt(), fullHeight.toInt()))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, -cropTop.toInt()) }
            }) {
                val beat = (frame - start).coerceAtLeast(0) / 1e9 * 0.7
                val baseRowH = size.height / (hiPitch - loPitch + 1)
                val row = (baseRowH * settings.verticalZoom).toFloat()
                val beatPx = (playbackBeatWidth * d * settings.horizontalZoom).toFloat()
                val pianoW = if (settings.showKeyboard) playbackKeyboardWidth * d else 0f
                val layout = SceneLayout(size, pianoW, row, beatPx, size.width / 3, centerPitch)
                val singer = demoSingerPitch(beat)
                val span = max(0f, layout.playheadX - pianoW)
                val steps = max(2, (span / (2 * d)).toInt())
                val trailBeats = span / beatPx
                val dotR = min(row * 0.85f, 11 * d)
                val trail = Path()
                for (i in 0..steps) {
                    val sampleBeat = beat - trailBeats * (1 - i.toDouble() / steps)
                    val yy = min(max(layout.y(demoSingerPitch(sampleBeat)), dotR), size.height - dotR)
                    val x = layout.x(sampleBeat, beat)
                    if (i == 0) trail.moveTo(x, yy) else trail.lineTo(x, yy)
                }
                val current = min(4, (beat / 4).toInt() % 4 + 1)
                // The timeline fills over the same four repetitions, so the two start over together.
                val demoLength = demoRepeatSpan * 4
                val timeline = if (settings.showTimeline) PlaybackTimelineMark((beat % demoLength) / demoLength) else null
                drawPlaybackScene(layout, beat, demoNotes, demoTexts, trail, singer, settings, paints, d,
                    current to 4, cropTop, cropBottom, 0f, demoRepeatLayout, timeline = timeline)
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") Defaults
}
