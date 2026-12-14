package net.youcansing.learn2sing.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.boolPref
import net.youcansing.learn2sing.core.doublePref
import net.youcansing.learn2sing.core.intPref
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.home.NewForYouFeed
import net.youcansing.learn2sing.i18n.AppLanguage
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.model.RecommendationDifficulty
import net.youcansing.learn2sing.progress.SkillLevelStore
import net.youcansing.learn2sing.ui.DifficultyStars
import net.youcansing.learn2sing.ui.Stepper
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.model.AutoMicDelay
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseBundle
import net.youcansing.learn2sing.model.ExerciseOrigin
import net.youcansing.learn2sing.model.FavouriteDisplay
import net.youcansing.learn2sing.model.PitchDetection
import net.youcansing.learn2sing.model.RecommendedExercises
import net.youcansing.learn2sing.model.ScoreTargetWindow
import net.youcansing.learn2sing.model.VocalRange
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.microphoneDelayKey
import net.youcansing.learn2sing.model.pitchName
import net.youcansing.learn2sing.screens.SettingsRoot
import net.youcansing.learn2sing.screens.home.ExerciseMultiPickerScreen
import net.youcansing.learn2sing.screens.home.RecommendationWhitelistScreen
import net.youcansing.learn2sing.screens.home.routesPopped
import net.youcansing.learn2sing.screens.intro.IntroTutorial
import net.youcansing.learn2sing.screens.playback.ExerciseIntroScreen
import net.youcansing.learn2sing.screens.playback.PitchDetectionTrial
import net.youcansing.learn2sing.screens.playback.PlaybackMode
import net.youcansing.learn2sing.screens.playback.PlaybackScreen
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.ui.CheckMenuItem
import net.youcansing.learn2sing.ui.CheckRow
import net.youcansing.learn2sing.ui.Chevron
import net.youcansing.learn2sing.ui.Durations
import net.youcansing.learn2sing.ui.Form
import net.youcansing.learn2sing.ui.FormFlash
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.FormScope
import net.youcansing.learn2sing.ui.LabelRow
import net.youcansing.learn2sing.ui.NavStack
import net.youcansing.learn2sing.ui.PickerRow
import net.youcansing.learn2sing.ui.Route
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.SliderRow
import net.youcansing.learn2sing.ui.StepperRow
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.ToggleRow
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.ui.symbol
import net.youcansing.learn2sing.visuals.VisualDefaults
import net.youcansing.learn2sing.visuals.colorFromHex
import java.util.UUID

/** The screens the Settings tab pushes. */
sealed interface SettingsRoute : Route {
    data class Screen(val id: SettingsScreenID) : SettingsRoute
    data object DelayIntro : SettingsRoute
    data object DelayPlayback : SettingsRoute
    data object DelayExercisePicker : SettingsRoute
    data class DelayExercisePlayback(val id: UUID) : SettingsRoute
    data object VocalRangeTest : SettingsRoute
    data object PitchDetectionTrialRun : SettingsRoute
    data object HomeCategories : SettingsRoute
    data object RecommendationWhitelist : SettingsRoute
    data object ExerciseCategories : SettingsRoute
    data object BackupExport : SettingsRoute
    class BackupImport(val bundle: ExerciseBundle) : SettingsRoute
    data object BlockedUsers : SettingsRoute
}

object SettingsTab {
    val nav = NavStack(SettingsRoot)

    init {
        nav.listeners += { old, new -> routesPopped(old, new) }
    }

    fun push(screen: SettingsScreenID) = nav.push(SettingsRoute.Screen(screen))

    /** Opens `screen` on top of the screens that lead to it. */
    fun open(screen: SettingsScreenID) {
        val path = screen.trail(SettingsScreenID.Root).drop(1).map { SettingsRoute.Screen(it) }
        if (nav.routes.drop(1) == path) return
        nav.popToRoot()
        path.forEach { nav.push(it) }
    }

    /** A search result tapped: go to its screen, then point it out there. */
    fun reveal(key: String) {
        val entry = SettingsCatalog.entry(key) ?: return
        open(entry.screen)
        SettingsSearch.pending = key
    }
}

val delayTestExercise: Exercise
    get() = Exercise(
        id = UUID.fromString("DE1A7E57-0000-4000-8000-000000000006"),
        name = L("Microphone Delay Test"),
        bpm = 80.0,
        details = L("This test measures how long it takes your microphone to pick up sound, so the app can line your singing up with the notes when scoring.\n\nA steady metronome will tick along with short markers labeled “clap”. Clap your hands once on every tick. The first four ticks are just to help you settle into the beat and aren't counted — keep clapping through the rest, sixteen in all.\n\nWhen it finishes, the delay between your claps and the ticks is measured and your microphone delay setting is updated automatically.\n\nFor the most accurate result, use headphones so the metronome isn't picked up by the microphone, and clap firmly."),
    )

@Composable
fun SettingsDestination(route: Route) {
    val nav = SettingsTab.nav
    LaunchedEffect(Unit) {
        // Another tab asked for a settings screen (a username needed, say).
        net.youcansing.learn2sing.screens.AppNavigation.pendingSettingsScreen?.let {
            net.youcansing.learn2sing.screens.AppNavigation.pendingSettingsScreen = null
            SettingsTab.open(it)
        }
    }
    when (route) {
        SettingsRoot -> RootSettingsScreen()
        is SettingsRoute.Screen -> when (route.id) {
            SettingsScreenID.Root -> RootSettingsScreen()
            SettingsScreenID.Profile -> ProfileScreen()
            SettingsScreenID.Audio -> AudioSettingsScreen()
            SettingsScreenID.Instruments -> InstrumentsScreen()
            SettingsScreenID.DelayChoice -> DelayChoiceScreen()
            SettingsScreenID.Visuals -> VisualsHubScreen()
            SettingsScreenID.Menus -> MenusVisualsScreen()
            SettingsScreenID.Playback -> PlaybackVisualsScreen()
            SettingsScreenID.Voice -> VoiceSettingsScreen()
            SettingsScreenID.HomeTab -> HomeTabSettingsScreen(
                openCategories = { nav.push(SettingsRoute.HomeCategories) },
                openWhitelist = { nav.push(SettingsRoute.RecommendationWhitelist) },
                openDifficultyRange = { SettingsTab.push(SettingsScreenID.DifficultyRange) })
            SettingsScreenID.DifficultyRange -> DifficultyRangeScreen()
            SettingsScreenID.ExercisesTab -> ExercisesTabSettingsScreen()
            SettingsScreenID.Backup -> BackupSettingsScreen()
            SettingsScreenID.Reset -> ResetSettingsScreen()
            SettingsScreenID.ResetScores -> ScoresResetScreen()
            SettingsScreenID.ResetSettings -> SettingsResetScreen()
            SettingsScreenID.ResetExercises -> ExercisesResetScreen()
            SettingsScreenID.ResetHome -> HomeResetScreen()
            SettingsScreenID.Language -> LanguageSettingsScreen()
            SettingsScreenID.Feedback -> FeedbackScreen()
        }
        // No difficulty, no time counted as practice and no headphones advice: this is the
        // delay test's stand-in, not an exercise, and a clap test doesn't detect pitch.
        SettingsRoute.DelayIntro -> ExerciseIntroScreen(delayTestExercise, showsDifficulty = false,
            recommendsHeadphones = false, countsAsPractice = false) { nav.push(SettingsRoute.DelayPlayback) }
        SettingsRoute.DelayPlayback -> PlaybackScreen(delayTestExercise, mode = PlaybackMode.ClapDelayTest)
        // The microphone is asked for over the list, before the run starts.
        SettingsRoute.DelayExercisePicker -> ExerciseMultiPickerScreen(null, { id ->
            net.youcansing.learn2sing.core.MicrophonePermission.askIfNeeded { nav.push(SettingsRoute.DelayExercisePlayback(id)) }
        }, L("Choose an Exercise"))
        is SettingsRoute.DelayExercisePlayback -> ExerciseStore.exercise(route.id)?.let {
            PlaybackScreen(it, mode = PlaybackMode.SungDelayTest, onDelayTestExit = {
                nav.popTo { r -> r == SettingsRoute.Screen(SettingsScreenID.Audio) }
            })
        }
        SettingsRoute.VocalRangeTest -> VocalRangeTestScreen { nav.popToRoot() }
        SettingsRoute.PitchDetectionTrialRun -> PitchDetectionTrial.exercise?.let { PlaybackScreen(it, mode = PlaybackMode.PitchDetectionTrial) }
        SettingsRoute.HomeCategories -> net.youcansing.learn2sing.screens.home.HomeCategoryEditScreen()
        SettingsRoute.RecommendationWhitelist -> RecommendationWhitelistScreen()
        SettingsRoute.ExerciseCategories -> net.youcansing.learn2sing.screens.exercises.ExerciseCategoryEditScreen()
        SettingsRoute.BackupExport -> ExerciseExportSelectionScreen()
        is SettingsRoute.BackupImport -> ExerciseImportSelectionScreen(route.bundle)
        SettingsRoute.BlockedUsers -> BlockedUsersScreen()
        else -> {}
    }
}

/**
 * A settings screen with its search field: typing narrows to the settings under this
 * screen, and a tapped result opens its screen and points the setting out.
 */
@Composable
fun SettingsForm(
    screen: SettingsScreenID,
    title: String = screen.title,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    background: Color = palette.groupedBackground,
    content: FormScope.() -> Unit,
) {
    var searchText by rememberSaveable { mutableStateOf("") }
    val query = searchText.trim()
    val listState = rememberLazyListState()
    val keyIndex = remember { HashMap<Any, Int>() }
    RevealPendingSetting(screen, listState, keyIndex)
    Screen(title = title, actions = actions, background = background) { padding ->
        // One list for both the settings and the search results, so the search field stays the same
        // field (and keeps focus and the cursor) while typing switches between them.
        Form(state = listState, contentPadding = PaddingValues(top = padding.calculateTopPadding()),
            keyIndex = if (query.isEmpty()) keyIndex else null) {
            item(key = "search") { SettingsSearchField(searchText, { searchText = it }, L("Search %s", screen.title)) }
            if (query.isEmpty()) content() else settingsSearchResults(query, screen) { searchText = "" }
        }
    }
}

/**
 * Scrolls to and flashes the setting a search result pointed at, once [screen] is showing.
 * Clearing `pending` restarts the effect, so the reveal itself runs in the screen's own scope.
 */
@Composable
fun RevealPendingSetting(screen: SettingsScreenID, listState: androidx.compose.foundation.lazy.LazyListState, keyIndex: Map<Any, Int>) {
    val pending = SettingsSearch.pending
    val scope = rememberCoroutineScope()
    LaunchedEffect(pending) {
        val key = pending ?: return@LaunchedEffect
        if (SettingsCatalog.entry(key)?.screen != screen) return@LaunchedEffect
        SettingsSearch.pending = null
        scope.launch {
            delay(400)
            keyIndex[key]?.let { index ->
                // A third of the way down what the list shows below its top padding,
                // which on the Playback screen is the room its preview takes. Measured
                // from the top of the list instead, the row there ends up behind the
                // tab bar, so far down does the padding start it.
                val info = listState.layoutInfo
                val shown = info.viewportSize.height - info.beforeContentPadding
                listState.animateScrollToItem(index, -shown / 3)
            }
            delay(400)
            FormFlash.flashing = key
            delay(1700)
            if (FormFlash.flashing == key) FormFlash.flashing = null
        }
    }
}

/** The settings under [screen] matching [query], each taking you to its own screen. */
fun net.youcansing.learn2sing.ui.FormScope.settingsSearchResults(query: String, screen: SettingsScreenID, clear: () -> Unit) {
    val results = SettingsCatalog.results(query, screen)
    if (results.isEmpty()) {
        item(key = "no-results") {
            Column(Modifier.fillMaxWidth().padding(top = 100.dp, start = 32.dp, end = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Search, null, tint = palette.secondaryLabel, modifier = Modifier.size(48.dp))
                Text(L("No Results for “%s”", query), style = TextStyles.title2, color = palette.label, textAlign = TextAlign.Center)
                Text(L("Check the spelling or try a new search."), style = TextStyles.subheadline,
                    color = palette.secondaryLabel, textAlign = TextAlign.Center)
            }
        }
        return
    }
    item(key = "results-top") { androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp)) }
    results.forEachIndexed { index, entry ->
        item(key = "result-${entry.key}") {
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            net.youcansing.learn2sing.ui.FormCell(isFirst = index == 0, isLast = index == results.lastIndex) {
                FormRow(onClick = {
                    // Out of the search, keyboard and all, as iOS's dismissSearch leaves
                    // it, so the setting pointed out isn't left under the keyboard.
                    focus.clearFocus()
                    clear()
                    SettingsTab.reveal(entry.key)
                }, help = L("Takes you to the screen this setting is on and points it out. Nothing is changed from here.")) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(entry.title, style = TextStyles.body, color = palette.label)
                        val parts = entry.screen.trail(screen).map { it.title }.toMutableList()
                        if (entry.section != null && entry.section != parts.lastOrNull()) parts += entry.section
                        Text(parts.joinToString(" › "), style = TextStyles.footnote, color = palette.secondaryLabel)
                    }
                    Chevron()
                }
            }
        }
    }
}

@Composable
fun SettingsSearchField(text: String, onChange: (String) -> Unit, prompt: String) =
    net.youcansing.learn2sing.screens.exercises.SearchField(text, onChange, prompt)

/** A row that opens another screen, with the setting's own help. */
fun net.youcansing.learn2sing.ui.SectionScope.hubRow(key: String, title: String, icon: ImageVector, onClick: () -> Unit) {
    row(key) { LabelRow(title, icon = icon, help = SettingsCatalog.help(key), onClick = onClick) }
}

private object LegalPage {
    fun url(privacy: Boolean): String {
        val german = LanguageManager.language == AppLanguage.German
        val page = if (privacy) (if (german) "datenschutz.html" else "privacy.html") else (if (german) "nutzungsbedingungen.html" else "terms.html")
        return "http://you-can-sing.net/$page"
    }
}

@Composable
private fun RootSettingsScreen() {
    val context = LocalContext.current
    fun open(url: String) = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    SettingsForm(SettingsScreenID.Root) {
        section(footerContent = {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)) {
                Text(L("Privacy Policy"), style = TextStyles.footnote, color = palette.accent,
                    modifier = Modifier.clickable { open(LegalPage.url(true)) }
                        .explain(L("How the app handles your data. Tapping it leaves the app and opens the privacy policy in your browser.")))
                Text(L("Terms of Use"), style = TextStyles.footnote, color = palette.accent,
                    modifier = Modifier.clickable { open(LegalPage.url(false)) }
                        .explain(L("The rules for using the app and its Community. Tapping it leaves the app and opens them in your browser.")))
            }
        }) {
            hubRow("profile", L("Profile"), Icons.Filled.AccountCircle) { SettingsTab.push(SettingsScreenID.Profile) }
            hubRow("audio", L("Audio"), Icons.Filled.VolumeUp) { SettingsTab.push(SettingsScreenID.Audio) }
            hubRow("voice", L("Voice"), Icons.Filled.RecordVoiceOver) { SettingsTab.push(SettingsScreenID.Voice) }
            hubRow("visuals", L("Visuals"), Icons.Filled.Palette) { SettingsTab.push(SettingsScreenID.Visuals) }
            hubRow("homeTab", L("Home Tab"), Icons.Filled.Home) { SettingsTab.push(SettingsScreenID.HomeTab) }
            hubRow("exercisesTab", L("Exercises Tab"), Icons.Filled.LibraryMusic) { SettingsTab.push(SettingsScreenID.ExercisesTab) }
            hubRow("reset", L("Reset"), Icons.Filled.RestartAlt) { SettingsTab.push(SettingsScreenID.Reset) }
            hubRow("backup", L("Backup"), Icons.Filled.FolderOpen) { SettingsTab.push(SettingsScreenID.Backup) }
            hubRow("language", SettingsCatalog.languageRowTitle, Icons.Filled.Public) { SettingsTab.push(SettingsScreenID.Language) }
            row("tutorial") { LabelRow(L("Tutorial"), icon = Icons.Filled.School, chevron = false, help = SettingsCatalog.help("tutorial")) { IntroTutorial.present() } }
            hubRow("feedback", L("Request a New Feature / Report a Bug"), Icons.Outlined.Feedback) { SettingsTab.push(SettingsScreenID.Feedback) }
        }
    }
}

// MARK: - Audio

@Composable
private fun AudioSettingsScreen() {
    var speaker by stringPref(AudioRouteManager.speakerKey, AudioRouteManager.automatic)
    var microphone by stringPref(AudioRouteManager.micKey, AudioRouteManager.builtInMic)
    var micDelayMs by doublePref(microphoneDelayKey, 0.0)
    var autoMicDelay by boolPref(AutoMicDelay.enabledKey, AutoMicDelay.defaultEnabled)
    var scoreSounds by boolPref(net.youcansing.learn2sing.audio.ScoreSounds.enabledKey, net.youcansing.learn2sing.audio.ScoreSounds.defaultEnabled)
    LaunchedEffect(Unit) { AudioRouteManager.refreshOptions() }
    fun options(list: List<String>, selection: String) = if (selection in list) list else list + selection
    SettingsForm(SettingsScreenID.Audio) {
        section {
            hubRow("audio.instruments", L("Instruments"), Icons.Filled.Piano) { SettingsTab.push(SettingsScreenID.Instruments) }
            // With the sound the notes are played in: the other thing the app itself plays.
            row("audio.scoreSounds") {
                ToggleRow(L("Score sounds"), scoreSounds, { scoreSounds = it; ProfileSync.scheduleUpload() },
                    help = SettingsCatalog.help("audio.scoreSounds"))
            }
        }
        section(L("Devices"), key = "section.audio.devices", headerHelp = SettingsCatalog.help("section.audio.devices").ifEmpty { null }) {
            row("audio.speaker") {
                PickerRow(L("Speaker"), options(AudioRouteManager.outputOptions, speaker), speaker,
                    { AudioRouteManager.displayName(it) }, { speaker = it }, help = SettingsCatalog.help("audio.speaker"))
            }
            row("audio.microphone") {
                PickerRow(L("Microphone"), options(AudioRouteManager.inputOptions, microphone), microphone,
                    { AudioRouteManager.displayName(it) }, { microphone = it }, help = SettingsCatalog.help("audio.microphone"))
            }
        }
        section(L("Scoring"), key = "section.audio.scoring") {
            row("audio.autoMicDelay") {
                ToggleRow(L("Automatically recognize microphone delay"), autoMicDelay, { autoMicDelay = it },
                    help = SettingsCatalog.help("audio.autoMicDelay"))
            }
            row("audio.micDelay") {
                var text by remember(micDelayMs) { mutableStateOf(formatMs(micDelayMs)) }
                var edited by remember { mutableStateOf(false) }
                fun commit() {
                    if (!edited) return
                    edited = false
                    text.replace(',', '.').toDoubleOrNull()?.let { v -> micDelayMs = v }
                }
                val currentCommit by androidx.compose.runtime.rememberUpdatedState(::commit)
                val focus = androidx.compose.ui.platform.LocalFocusManager.current
                // Leaving the screen with the field still focused keeps what was typed.
                DisposableEffect(Unit) { onDispose { currentCommit() } }
                FormRow(help = SettingsCatalog.help("audio.micDelay")) {
                    val color = if (autoMicDelay) palette.secondaryLabel else palette.label
                    Text(L("Microphone delay"), style = TextStyles.body, color = color, modifier = Modifier.weight(1f))
                    BasicTextField(
                        value = text,
                        onValueChange = { new ->
                            text = new.filter { it.isDigit() || it == '.' || it == ',' || it == '-' }
                            edited = true
                        },
                        enabled = !autoMicDelay,
                        singleLine = true,
                        textStyle = TextStyles.body.copy(color = color, textAlign = TextAlign.End),
                        cursorBrush = SolidColor(palette.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focus.clearFocus() }),
                        modifier = Modifier.width(70.dp).onFocusChanged {
                            if (!it.isFocused) commit()
                        },
                    )
                    Text(L("ms"), style = TextStyles.body, color = palette.secondaryLabel)
                }
            }
            if (!autoMicDelay) {
                row("audio.delayTest") {
                    LabelRow(L("Test for Delay"), icon = Icons.Filled.Timer, chevron = false, titleColor = palette.accent,
                        help = SettingsCatalog.help("audio.delayTest")) { SettingsTab.push(SettingsScreenID.DelayChoice) }
                }
            }
        }
    }
}

private fun formatMs(ms: Double): String = if (ms == Math.floor(ms)) ms.toLong().toString() else ms.toString()

@Composable
private fun DelayChoiceScreen() {
    SettingsForm(SettingsScreenID.DelayChoice) {
        section(L("Choose a Test"), key = "section.delay.choose") {
            hubRow("delay.sung", L("Sing an Exercise (Recommended)"), Icons.Filled.Mic) { SettingsTab.nav.push(SettingsRoute.DelayExercisePicker) }
            hubRow("delay.clap", L("Clap Test (Inaccurate)"), Icons.Filled.Timer) { SettingsTab.nav.push(SettingsRoute.DelayIntro) }
        }
    }
}

// MARK: - Voice

@Composable
private fun VoiceSettingsScreen() {
    var vocalRangeRaw by stringPref(VocalRange.storageKey, "")
    var customLow by intPref(VocalRange.customLowKey, VocalRange.customDefault.first)
    var customHigh by intPref(VocalRange.customHighKey, VocalRange.customDefault.second)
    var targetWindow by intPref(ScoreTargetWindow.storageKey, ScoreTargetWindow.defaultPercent)
    var detectionRaw by stringPref(PitchDetection.storageKey, PitchDetection.defaultValue.raw)
    var adjusting by remember { mutableStateOf(false) }
    var activity by remember { mutableIntStateOf(0) }
    LaunchedEffect(activity) {
        if (!adjusting) return@LaunchedEffect
        delay(2000)
        adjusting = false
    }
    val isCustom = vocalRangeRaw == VocalRange.Custom.raw
    val pitches = (loPitch..hiPitch).toList()
    SettingsForm(SettingsScreenID.Voice) {
        section(L("Vocal Range"), key = "section.voice.range") {
            row("voice.range") {
                PickerRow(L("Vocal range"), listOf("") + VocalRange.entries.map { it.raw }, vocalRangeRaw,
                    { if (it.isEmpty()) L("Not set") else L(it) }, { vocalRangeRaw = it }, help = SettingsCatalog.help("voice.range"))
            }
            if (isCustom) {
                row("voice.lowestNote") {
                    PickerRow(L("Lowest note"), pitches, customLow, { pitchName(it) }, {
                        customLow = it
                        if (it > customHigh) customHigh = it
                    }, help = SettingsCatalog.help("voice.lowestNote"))
                }
                row("voice.highestNote") {
                    PickerRow(L("Highest note"), pitches, customHigh, { pitchName(it) }, {
                        customHigh = it
                        if (it < customLow) customLow = it
                    }, help = SettingsCatalog.help("voice.highestNote"))
                }
            }
            row("voice.test") {
                LabelRow(L("Test Vocal Range"), icon = Icons.Filled.GraphicEq, chevron = false, titleColor = palette.accent,
                    help = SettingsCatalog.help("voice.test")) { SettingsTab.nav.push(SettingsRoute.VocalRangeTest) }
            }
        }
        section(L("Pitch Detection"), key = "section.voice.pitchDetection", headerHelp = SettingsCatalog.help("section.voice.pitchDetection")) {
            val selected = PitchDetection.from(detectionRaw) ?: PitchDetection.defaultValue
            PitchDetection.entries.forEach { detection ->
                row(SettingsCatalog.pitchDetectionKey(detection)) {
                    CheckRow(detection.title, detection == selected, { detectionRaw = detection.raw }, help = detection.help)
                }
            }
            row("voice.pitchDetection.try") {
                LabelRow(L("Try It Out"), icon = Icons.Filled.PlayCircleOutline, chevron = false, titleColor = palette.accent,
                    enabled = PitchDetectionTrial.exercise != null, help = PitchDetectionTrial.help) {
                    net.youcansing.learn2sing.core.MicrophonePermission.askIfNeeded {
                        SettingsTab.nav.push(SettingsRoute.PitchDetectionTrialRun)
                    }
                }
            }
        }
        section(L("Score Calculation"), key = "section.voice.score") {
            row("voice.targetWindow") {
                Column {
                    SliderRow(
                        value = targetWindow.toFloat(),
                        onValueChange = {
                            val percent = ScoreTargetWindow.clamped(Math.round(it))
                            if (percent != targetWindow) {
                                targetWindow = percent
                                adjusting = true
                                activity += 1
                            }
                        },
                        range = ScoreTargetWindow.range.first.toFloat()..ScoreTargetWindow.range.last.toFloat(),
                        title = L("Target window size"),
                        valueText = "$targetWindow%",
                        help = SettingsCatalog.help("voice.targetWindow"),
                        onValueChangeFinished = { activity += 1 },
                    )
                    AnimatedVisibility(adjusting, enter = fadeIn(), exit = fadeOut()) { TargetWindowPreview(targetWindow) }
                }
            }
        }
    }
}

@Composable
private fun TargetWindowPreview(percent: Int) {
    val green = colorFromHex(VisualDefaults.noteColor)
    val height = 64.dp
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(220.dp, height).clip(RoundedCornerShape((64 * VisualDefaults.noteRoundness / 2).dp))
                .background(palette.secondaryLabel.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxWidth().height(height * ScoreTargetWindow.fraction(percent).toFloat()).background(green))
        }
        Text(L("The part of the note you have to hit for it to count"), style = TextStyles.footnote, color = green,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
    }
}

// MARK: - Home & Exercises tabs

@Composable
fun HomeTabSettingsScreen(openCategories: () -> Unit, openWhitelist: () -> Unit, openDifficultyRange: () -> Unit) {
    var practiceMinutes by intPref(RecommendedExercises.minutesKey, RecommendedExercises.defaultMinutes)
    var asList by boolPref(RecommendedExercises.asListKey, RecommendedExercises.defaultAsList)
    var limitScales by boolPref(RecommendedExercises.limitScalesKey, RecommendedExercises.defaultLimitScales)
    var newForYouCount by intPref(NewForYouFeed.countKey, NewForYouFeed.defaultCount)
    var whitelistMenu by remember { mutableStateOf(false) }
    val origins = ExerciseStore.autoWhitelistOrigins
    SettingsForm(SettingsScreenID.HomeTab) {
        section {
            row("homeTab.customise") { LabelRow(L("Customize your Home tab"), help = SettingsCatalog.help("homeTab.customise"), onClick = openCategories) }
        }
        section(L("Recommendations"), key = "section.homeTab.recommendations") {
            row("homeTab.asList") {
                ToggleRow(L("Show recommendations as list"), asList, { asList = it }, help = SettingsCatalog.help("homeTab.asList"))
            }
            row("homeTab.practiceGoal") {
                StepperRow(L("Daily practice goal"), Durations.practice(practiceMinutes * 60),
                    onDecrement = { practiceMinutes = maxOf(RecommendedExercises.minutesRange.first, practiceMinutes - RecommendedExercises.minutesStep) },
                    onIncrement = { practiceMinutes = minOf(RecommendedExercises.minutesRange.last, practiceMinutes + RecommendedExercises.minutesStep) },
                    canDecrement = practiceMinutes > RecommendedExercises.minutesRange.first,
                    canIncrement = practiceMinutes < RecommendedExercises.minutesRange.last,
                    help = SettingsCatalog.help("homeTab.practiceGoal"))
            }
            row("homeTab.autoWhitelist") {
                Box {
                    LabelRow(L("Automatically whitelisted exercises"), value = "${origins.size}/${ExerciseOrigin.entries.size}",
                        chevron = false, help = SettingsCatalog.help("homeTab.autoWhitelist")) { whitelistMenu = true }
                    DropdownMenu(whitelistMenu, { whitelistMenu = false }) {
                        ExerciseOrigin.entries.forEach { origin ->
                            CheckMenuItem(origin.label, origin in origins, symbol(origin.icon)) {
                                ExerciseStore.updateAutoWhitelistOrigins(if (origin in origins) origins - origin else origins + origin)
                            }
                        }
                    }
                }
            }
            row("homeTab.whitelist") {
                LabelRow(L("Whitelisted exercises"), value = "${ExerciseStore.recommendationWhitelist.size}",
                    help = SettingsCatalog.help("homeTab.whitelist"), onClick = openWhitelist)
            }
            row("homeTab.difficultyRange") {
                // "Auto", or the singer's own range in stars, followed by a star.
                val summary = (RecommendationDifficulty.current as? RecommendationDifficulty.Custom)?.let { custom ->
                    val format = java.text.NumberFormat.getNumberInstance(LanguageManager.language.locale).apply { maximumFractionDigits = 1 }
                    "${format.format(custom.lowest / RecommendationDifficulty.pointsPerStar)}–${format.format(custom.highest / RecommendationDifficulty.pointsPerStar)} ★"
                }
                Defaults.version(RecommendationDifficulty.autoKey).intValue
                Defaults.version(RecommendationDifficulty.lowestKey).intValue
                Defaults.version(RecommendationDifficulty.highestKey).intValue
                LabelRow(L("Difficulty range"), value = summary ?: L("Auto"), help = SettingsCatalog.help("homeTab.difficultyRange"),
                    onClick = openDifficultyRange)
            }
            row("homeTab.limitScales") {
                ToggleRow(L("Limit scales to 1/3"), limitScales, { limitScales = it }, help = SettingsCatalog.help("homeTab.limitScales"))
            }
        }
        section(L("New for You"), key = "section.homeTab.newForYou") {
            row("homeTab.reloadNewForYou") {
                FormRow(onClick = {
                    AppScope.launch {
                        if (NewForYouFeed.isFetching) return@launch
                        NewForYouFeed.refresh()
                        if (NewForYouFeed.didFail) ToastCenter.show(L("Couldn't Reload New for You"), Icons.Filled.Warning)
                        else ToastCenter.show(L("New for You Reloaded!"))
                    }
                }, help = SettingsCatalog.help("homeTab.reloadNewForYou")) {
                    Text(L("Reload New for You"), style = TextStyles.body, color = palette.accent, modifier = Modifier.weight(1f))
                    if (NewForYouFeed.isFetching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }
            row("homeTab.newForYouCount") {
                StepperRow(L("Number of exercises in New for You"), "$newForYouCount",
                    onDecrement = { newForYouCount = NewForYouFeed.clamped(newForYouCount - 1) },
                    onIncrement = { newForYouCount = NewForYouFeed.clamped(newForYouCount + 1) },
                    canDecrement = newForYouCount > NewForYouFeed.countRange.first,
                    canIncrement = newForYouCount < NewForYouFeed.countRange.last,
                    help = SettingsCatalog.help("homeTab.newForYouCount"))
            }
        }
    }
}

@Composable
private fun ExercisesTabSettingsScreen() {
    var marks by boolPref(FavouriteDisplay.marksKey, FavouriteDisplay.defaultMarks)
    var onTop by boolPref(FavouriteDisplay.onTopKey, FavouriteDisplay.defaultOnTop)
    SettingsForm(SettingsScreenID.ExercisesTab) {
        section {
            row("exercisesTab.customise") {
                LabelRow(L("Customize your Exercises tab"), help = SettingsCatalog.help("exercisesTab.customise")) {
                    SettingsTab.nav.push(SettingsRoute.ExerciseCategories)
                }
            }
        }
        section(L("Favorites"), key = "section.exercisesTab.favourites") {
            row("exercisesTab.markFavourites") {
                ToggleRow(L("Mark favorites in Exercises tab"), marks, { marks = it }, help = SettingsCatalog.help("exercisesTab.markFavourites"))
            }
            if (marks) row("exercisesTab.favouritesOnTop") {
                ToggleRow(L("Show favorite exercises on top"), onTop, { onTop = it }, help = SettingsCatalog.help("exercisesTab.favouritesOnTop"))
            }
        }
    }
}

// MARK: - Language

@Composable
private fun LanguageSettingsScreen() {
    val choice = LanguageManager.choice
    val device = LanguageManager.deviceLanguage
    SettingsForm(SettingsScreenID.Language) {
        section(L("App Language"), key = "section.language.app",
            footer = L("Applies to the app's own screens and the exercises it came with. Your own exercise names and notes are left as you wrote them. This setting is kept on this device only, so reinstalling the app returns it to “Automatic”.")) {
            // Automatic, named with the language it stands for, checked on its own and
            // never alongside the row of the language it currently comes out as.
            row("language.automatic") {
                val title = SettingsCatalog.automaticLanguageTitle(device)
                val english = SettingsCatalog.automaticLanguageEnglishTitle(device)
                CheckRow(title, choice == net.youcansing.learn2sing.i18n.LanguageChoice.Automatic,
                    { LanguageManager.choose(net.youcansing.learn2sing.i18n.LanguageChoice.Automatic) },
                    help = SettingsCatalog.help("language.automatic"),
                    subtitle = if (english != title) english else null)
            }
            AppLanguage.entries.forEach { language ->
                row(SettingsCatalog.languageKey(language)) {
                    CheckRow(language.nativeName, choice == net.youcansing.learn2sing.i18n.LanguageChoice.Specific(language),
                        { LanguageManager.choose(net.youcansing.learn2sing.i18n.LanguageChoice.Specific(language)) },
                        subtitle = if (language.englishName != language.nativeName) language.englishName else null)
                }
            }
        }
    }
}


/**
 * Settings ▸ Home Tab ▸ Difficulty Range: how hard what "Recommended" suggests may be.
 * "Auto" works the range out from the singer's level and shows it; off, each end is set
 * in half stars.
 */
@Composable
fun DifficultyRangeScreen() {
    var isAuto by boolPref(RecommendationDifficulty.autoKey, RecommendationDifficulty.defaultAuto)
    Defaults.version(RecommendationDifficulty.lowestKey).intValue
    Defaults.version(RecommendationDifficulty.highestKey).intValue
    val storedLowest = Defaults.int(RecommendationDifficulty.lowestKey)
    val storedHighest = Defaults.int(RecommendationDifficulty.highestKey)
    val skill = SkillLevelStore.level
    val step = RecommendationDifficulty.step
    val scale = RecommendationDifficulty.scale
    val (customLowest, customHighest) = RecommendationDifficulty.sanitized(
        (storedLowest ?: scale.first).toDouble(), (storedHighest ?: scale.last).toDouble())
    val bounds = RecommendationDifficulty.resolved(isAuto, storedLowest, storedHighest).bounds(skill)

    @Composable
    fun stars(title: String, value: Double) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = TextStyles.body, color = palette.label)
            DifficultyStars(value / 100)
        }
    }

    SettingsForm(SettingsScreenID.DifficultyRange) {
        section {
            row("difficultyRange.skillLevel") {
                FormRow(help = SettingsCatalog.help("difficultyRange.skillLevel")) { stars(L("Your skill level"), skill) }
            }
        }
        section {
            row("difficultyRange.auto") {
                ToggleRow(L("Auto"), isAuto, { auto ->
                    // Switched off for the first time, it starts from the range Auto had.
                    if (!auto && (storedLowest == null || storedHighest == null)) {
                        val (low, high) = RecommendationDifficulty.startingCustom(skill)
                        Defaults.set(RecommendationDifficulty.lowestKey, low)
                        Defaults.set(RecommendationDifficulty.highestKey, high)
                    }
                    isAuto = auto
                    ProfileSync.scheduleUpload()
                }, help = SettingsCatalog.help("difficultyRange.auto"))
            }
            row("difficultyRange.lowest") {
                FormRow(help = SettingsCatalog.help("difficultyRange.lowest")) {
                    Box(Modifier.weight(1f)) { stars(L("Lowest difficulty"), bounds.start) }
                    if (!isAuto) Stepper(
                        onDecrement = { Defaults.set(RecommendationDifficulty.lowestKey, maxOf(scale.first, customLowest - step)); ProfileSync.scheduleUpload() },
                        onIncrement = { Defaults.set(RecommendationDifficulty.lowestKey, minOf(customHighest - step, customLowest + step)); ProfileSync.scheduleUpload() },
                        canDecrement = customLowest > scale.first, canIncrement = customLowest + step < customHighest)
                }
            }
            row("difficultyRange.highest") {
                FormRow(help = SettingsCatalog.help("difficultyRange.highest")) {
                    Box(Modifier.weight(1f)) { stars(L("Highest difficulty"), bounds.endInclusive) }
                    if (!isAuto) Stepper(
                        onDecrement = { Defaults.set(RecommendationDifficulty.highestKey, maxOf(customLowest + step, customHighest - step)); ProfileSync.scheduleUpload() },
                        onIncrement = { Defaults.set(RecommendationDifficulty.highestKey, minOf(scale.last, customHighest + step)); ProfileSync.scheduleUpload() },
                        canDecrement = customHighest - step > customLowest, canIncrement = customHighest < scale.last)
                }
            }
        }
    }
}
