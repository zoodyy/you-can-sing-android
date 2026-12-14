package net.youcansing.learn2sing.screens.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.i18n.AppLanguage
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.model.AutoMicDelay
import net.youcansing.learn2sing.model.FavouriteDisplay
import net.youcansing.learn2sing.model.Instrument
import net.youcansing.learn2sing.model.PitchDetection
import net.youcansing.learn2sing.model.VocalRange
import net.youcansing.learn2sing.profile.UserProfile
import net.youcansing.learn2sing.screens.playback.PitchDetectionTrial
import net.youcansing.learn2sing.settings.ResettableSettings
import net.youcansing.learn2sing.visuals.PlayheadStyle
import net.youcansing.learn2sing.visuals.VisualDefaults
import net.youcansing.learn2sing.visuals.VisualKeys
import java.text.Normalizer
import java.util.Locale

/** The screens of the Settings tab, each with the one it is opened from. */
enum class SettingsScreenID {
    Root, Profile, Audio, Instruments, DelayChoice, Visuals, Menus, Playback, Voice, HomeTab, DifficultyRange, ExercisesTab,
    Backup, Reset, ResetScores, ResetSettings, ResetExercises, ResetHome, Language, Feedback;

    val parent: SettingsScreenID?
        get() = when (this) {
            Root -> null
            Profile, Audio, Visuals, Voice, HomeTab, ExercisesTab, Backup, Reset, Language, Feedback -> Root
            Instruments, DelayChoice -> Audio
            Menus, Playback -> Visuals
            DifficultyRange -> HomeTab
            ResetScores, ResetSettings, ResetExercises, ResetHome -> Reset
        }

    val title: String
        get() = when (this) {
            Root -> L("Settings")
            Profile -> L("Profile")
            Audio -> L("Audio")
            Instruments -> L("Instruments")
            DelayChoice -> L("Test for Delay")
            Visuals -> L("Visuals")
            Menus -> L("Menus")
            Playback -> L("Playback")
            Voice -> L("Voice")
            HomeTab -> L("Home Tab")
            DifficultyRange -> L("Difficulty Range")
            ExercisesTab -> L("Exercises Tab")
            Backup -> L("Backup")
            Reset -> L("Reset")
            ResetScores -> L("Scores")
            ResetSettings -> L("Settings")
            ResetExercises -> L("Exercises")
            ResetHome -> L("Home")
            Language -> L("Language")
            Feedback -> L("Request a New Feature / Report a Bug")
        }

    /** This screen and every screen reached through it. */
    val subtree: Set<SettingsScreenID>
        get() {
            val found = mutableSetOf(this)
            var added = true
            while (added) {
                added = false
                for (screen in entries) {
                    val parent = screen.parent ?: continue
                    if (parent in found && found.add(screen)) added = true
                }
            }
            return found
        }

    fun trail(origin: SettingsScreenID): List<SettingsScreenID> {
        val chain = ArrayList<SettingsScreenID>()
        var screen: SettingsScreenID? = this
        while (screen != null) {
            chain += screen
            if (screen == origin) break
            screen = screen.parent
        }
        return chain.reversed()
    }
}

/** One setting the Settings search can find: where it is, what it is called, what it does. */
class SettingsEntry(
    val key: String,
    val screen: SettingsScreenID,
    val section: String?,
    val title: String,
    val help: String,
    val isAvailable: () -> Boolean,
)

/** Every setting's title and help text, in the app's language — what the rows' press and
 *  hold help and the Settings search are both built from. */
object SettingsCatalog {
    private var cachedLanguage: AppLanguage? = null
    private var cached: List<SettingsEntry> = emptyList()
    private var byKey: Map<String, SettingsEntry> = emptyMap()

    val entries: List<SettingsEntry>
        get() {
            rebuildIfNeeded()
            return cached
        }

    fun entry(key: String): SettingsEntry? {
        rebuildIfNeeded()
        return byKey[key]
    }

    fun help(key: String): String = entry(key)?.help ?: ""

    fun results(query: String, under: SettingsScreenID): List<SettingsEntry> {
        val reachable = under.subtree
        val byTitle = ArrayList<SettingsEntry>()
        val byHelp = ArrayList<SettingsEntry>()
        for (entry in entries) {
            if (entry.screen !in reachable || !entry.isAvailable()) continue
            if (matches(entry.title, query)) byTitle += entry
            else if (matches(entry.help, query)) byHelp += entry
        }
        return byTitle + byHelp
    }

    private fun folded(text: String) =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)

    private fun matches(text: String, query: String) = folded(text).contains(folded(query))

    private fun rebuildIfNeeded() {
        val language = LanguageManager.language
        if (cachedLanguage == language) return
        cachedLanguage = language
        cached = build()
        byKey = cached.associateBy { it.key }
    }

    private fun flag(key: String, default: Boolean) = Defaults.bool(key) ?: default
    private val showsLines get() = flag(VisualKeys.showLines, VisualDefaults.showLines)
    private val showsPitches get() = flag(VisualKeys.showPitches, VisualDefaults.showPitches)
    private val picksPitchNameColor get() = showsPitches && !flag(VisualKeys.autoPitchNameColor, VisualDefaults.autoPitchNameColor)
    private val playheadIsDots get() = (Defaults.string(VisualKeys.playheadStyle) ?: VisualDefaults.playheadStyle) == PlayheadStyle.Dots.raw
    private val countsRepetitions get() = flag(VisualKeys.showRepetitionCounter, VisualDefaults.showRepetitionCounter)
    private val showsTimeline get() = flag(VisualKeys.showTimeline, VisualDefaults.showTimeline)
    private val hasCustomVocalRange get() = Defaults.string(VocalRange.storageKey) == VocalRange.Custom.raw
    private val setsDelayByHand get() = !AutoMicDelay.isEnabled
    private val hasUsername get() = UserProfile.currentUsername.isNotEmpty()

    fun instrumentKey(instrument: Instrument) = "instrument.${instrument.raw}"
    fun pitchDetectionKey(detection: PitchDetection) = "voice.pitchDetection.${detection.raw}"
    fun resetCategoryKey(category: ResettableSettings) = "reset.settings.${category.name.replaceFirstChar { it.lowercase() }}"
    fun languageKey(language: AppLanguage) = "language.${language.code}"

    /** The Settings row that leads to the Language screen. In any language but English it
     *  carries the English word as well, "Sprache (Language)", so someone who picked a
     *  language they can't read by mistake can still find the way back. */
    val languageRowTitle: String
        get() {
            val title = L("Language")
            return if (LanguageManager.language == AppLanguage.English) title else "$title (Language)"
        }

    /** Automatic's row in the app's language, "Automatisch (Deutsch)". */
    fun automaticLanguageTitle(language: AppLanguage): String = L("Automatic (%s)", language.nativeNameInline)

    /** The same row's English line, "Automatic (German)". */
    fun automaticLanguageEnglishTitle(language: AppLanguage): String = "Automatic (${language.englishNameInline})"

    private fun build(): List<SettingsEntry> {
        val list = ArrayList<SettingsEntry>()
        fun add(key: String, screen: SettingsScreenID, section: String? = null, title: String, help: String,
                available: () -> Boolean = { true }) {
            list += SettingsEntry(key, screen, section, title, help, available)
        }
        fun heading(key: String, screen: SettingsScreenID, title: String, help: String = "", available: () -> Boolean = { true }) =
            add(key, screen, null, title, help, available)

        add("profile", SettingsScreenID.Root, title = L("Profile"), help = L("Your username, picture and description, as other users see them on the Community tab."))
        add("audio", SettingsScreenID.Root, title = L("Audio"), help = L("Instruments, playback and recording devices, and the microphone delay used for scoring."))
        add("voice", SettingsScreenID.Root, title = L("Voice"), help = L("Your vocal range, the test that measures it, how quickly your pitch line follows your voice, and how precisely you have to hit a note for it to count."))
        add("visuals", SettingsScreenID.Root, title = L("Visuals"), help = L("Theme, orientation and the look of the playback screen."))
        add("homeTab", SettingsScreenID.Root, title = L("Home Tab"), help = L("How the Home tab is put together: which categories it shows and in what order, and the recommendations it suggests."))
        add("exercisesTab", SettingsScreenID.Root, title = L("Exercises Tab"), help = L("How the Exercises tab is put together: its categories, and how your favorites are marked and ordered."))
        add("reset", SettingsScreenID.Root, title = L("Reset"), help = L("Delete your scores, exercises and Home tab lists, or put your settings back to how the app started out."))
        add("backup", SettingsScreenID.Root, title = L("Backup"), help = L("Export your exercise library to a file, or import one."))
        add("language", SettingsScreenID.Root, title = languageRowTitle, help = L("The language the app is displayed in. Kept on this device only."))
        add("tutorial", SettingsScreenID.Root, title = L("Tutorial"), help = L("Play the introduction the app opens with on its first launch again."))
        add("feedback", SettingsScreenID.Root, title = L("Request a New Feature / Report a Bug"), help = L("Write to the developer: report something that's broken, ask for a feature, or say what you make of the app."))

        add("profile.picture", SettingsScreenID.Profile, L("Profile Picture"), L("Profile Picture"), L("Picks a picture from your photos to show on your public profile."), { hasUsername })
        add("profile.username", SettingsScreenID.Profile, L("Username"), L("Username"), L("The name shown beside the exercises you share. No two users can have the same one."))
        add("profile.description", SettingsScreenID.Profile, L("Profile Description"), L("Profile Description"), L("A few words about yourself, shown at the top of your profile in the Community tab."), { hasUsername })
        add("profile.joinDate", SettingsScreenID.Profile, title = L("Make your join date public"), help = L("Shows other users how long you have had the app, under your profile description."), available = { hasUsername })
        heading("profile.blockedUsers", SettingsScreenID.Profile, L("Blocked Users"), L("The users you blocked from a report. You don't see their exercises or profile anywhere in the app until you unblock them."))

        val routeHelp = L("“Automatic” uses connected earphones (e.g. AirPods) when available, otherwise the phone.")
        add("audio.instruments", SettingsScreenID.Audio, title = L("Instruments"), help = L("Choose the sound that plays the notes."))
        add("audio.scoreSounds", SettingsScreenID.Audio, title = L("Score sounds"),
            help = L("Plays ticks while your score counts up and a sound as it lands. Good news adds a few notes, and a personal record or 100% a fanfare."))
        heading("section.audio.devices", SettingsScreenID.Audio, L("Devices"))
        add("audio.speaker", SettingsScreenID.Audio, L("Devices"), L("Speaker"), routeHelp)
        add("audio.microphone", SettingsScreenID.Audio, L("Devices"), L("Microphone"), routeHelp)
        heading("section.audio.scoring", SettingsScreenID.Audio, L("Scoring"))
        add("audio.autoMicDelay", SettingsScreenID.Audio, L("Scoring"), L("Automatically recognize microphone delay"),
            L("Sets the delay below for you: every exercise you play to the end is scored at every delay it could have been sung at, and you get the highest of those scores. The delay below is the average of your last 15 runs with the same microphone and speaker, leaving out any that are far off the rest. Turn it off to measure the delay yourself and type it in."))
        add("audio.micDelay", SettingsScreenID.Audio, L("Scoring"), L("Microphone delay"),
            L("Compensates for the lag between singing and pitch detection. Only the score is affected, playback and visuals are unchanged. While the setting above is on it is worked out for you and can't be edited here."))
        add("audio.delayTest", SettingsScreenID.Audio, L("Scoring"), L("Test for Delay"),
            L("Compensates for the lag between singing and pitch detection. Only the score is affected — playback and visuals are unchanged. Run the test to measure it automatically."), { setsDelayByHand })

        val instrumentHelp = L("Tap the name to play the exercises' notes with this sound. The speaker plays a sample of it.")
        for (instrument in Instrument.entries) add(instrumentKey(instrument), SettingsScreenID.Instruments, title = instrument.title, help = instrumentHelp)

        heading("section.delay.choose", SettingsScreenID.DelayChoice, L("Choose a Test"), available = { setsDelayByHand })
        add("delay.sung", SettingsScreenID.DelayChoice, L("Choose a Test"), L("Sing an Exercise (Recommended)"),
            L("Sing one of your own exercises, then slide your recorded singing until it lines up with the notes. Takes longer, but you see exactly what you're setting."), { setsDelayByHand })
        add("delay.clap", SettingsScreenID.DelayChoice, L("Choose a Test"), L("Clap Test (Inaccurate)"),
            L("Clap along with a metronome and the app works the delay out for you. Quick, but it needs headphones and firm claps to be accurate."), { setsDelayByHand })

        add("visuals.theme", SettingsScreenID.Visuals, title = L("Theme"), help = L("Sets the app's appearance. “System” matches your device's light or dark setting."))
        heading("section.visuals.orientation", SettingsScreenID.Visuals, L("Orientation"))
        add("visuals.orientation", SettingsScreenID.Visuals, L("Orientation"), L("Lock orientation"), L("Keeps the app in the chosen orientation. “Don't lock” lets it rotate with your device."))
        add("visuals.menus", SettingsScreenID.Visuals, title = L("Menus"), help = L("Customize how the app's own screens and lists look."))
        add("visuals.playback", SettingsScreenID.Visuals, title = L("Playback"), help = L("Customize how the note-scrolling playback screen looks."))

        heading("section.menus.exerciseLists", SettingsScreenID.Menus, L("Exercise Lists"))
        add("menus.previewColor", SettingsScreenID.Menus, L("Exercise Lists"), L("Exercise preview color"), L("Sets the color of the small note pattern drawn beside each exercise in the lists."))

        val repetitionHelp = L("Shows which repetition you're on out of the total, e.g. “2/5”. Hidden for exercises that don't repeat.")
        val templateFileHelp = L("Export saves the current visual settings as a template file you can share. Import loads a template file and applies it.")
        heading("section.playback.notes", SettingsScreenID.Playback, L("Notes"))
        add("playback.noteColor", SettingsScreenID.Playback, L("Notes"), L("Note color"), L("The color the notes to sing are drawn in."))
        add("playback.playingNoteColor", SettingsScreenID.Playback, L("Notes"), L("Playing note color"), L("The color a note takes on while it is the one being sung."))
        add("playback.noteRoundness", SettingsScreenID.Playback, L("Notes"), L("Note roundness"), L("How rounded the ends of the notes are, from square to fully rounded."))
        heading("section.playback.zoom", SettingsScreenID.Playback, L("Zoom & Position"))
        add("playback.verticalZoom", SettingsScreenID.Playback, L("Zoom & Position"), L("Vertical zoom"), L("How tall a pitch is. Turn it up to spread the notes apart, down to fit more of your range on screen."))
        add("playback.horizontalZoom", SettingsScreenID.Playback, L("Zoom & Position"), L("Horizontal zoom"), L("How wide a beat is. Turn it down to see more of what is coming."))
        heading("section.playback.background", SettingsScreenID.Playback, L("Background"))
        add("playback.showLines", SettingsScreenID.Playback, L("Background"), L("Show horizontal lines"), L("Draws a striped lane for every pitch behind the notes, like piano keys laid on their side."))
        add("playback.background", SettingsScreenID.Playback, L("Background"), L("Background color"), L("The color behind the notes while the lanes are switched off."), { !showsLines })
        add("playback.showKeyboard", SettingsScreenID.Playback, L("Background"), L("Show keyboard"), L("Draws a piano keyboard down the left-hand side, so you can see which key each note sits on."))
        add("playback.showPitches", SettingsScreenID.Playback, L("Background"), L("Show pitches"), L("Writes the note names (C4, A3 …) down the left-hand side."))
        add("playback.autoPitchNameColor", SettingsScreenID.Playback, L("Background"), L("Automatic pitch name color"),
            L("Draws each pitch name in a color that stands out where it sits: dark on the white keys, light on the black ones, and light over the background while the keyboard is hidden. Turn it off to pick the color yourself."), { showsPitches })
        add("playback.pitchNameColor", SettingsScreenID.Playback, L("Background"), L("Pitch name color"),
            L("Sets the color of the pitch names (C4, A3 …) down the left-hand side of the playback screen."), { picksPitchNameColor })
        heading("section.playback.text", SettingsScreenID.Playback, L("Text"))
        add("playback.textColor", SettingsScreenID.Playback, L("Text"), L("Text color"), L("The color of the labels written over the notes in the note editor."))
        add("playback.textFont", SettingsScreenID.Playback, L("Text"), L("Text font"), L("The typeface those labels are written in."))
        heading("section.playback.singer", SettingsScreenID.Playback, L("Singing Indicator"))
        add("playback.singerSize", SettingsScreenID.Playback, L("Singing Indicator"), L("Size"), L("How big the dot that follows your voice is."))
        add("playback.singerInner", SettingsScreenID.Playback, L("Singing Indicator"), L("Inner color"), L("The fill of the dot that follows your voice."))
        add("playback.singerOuter", SettingsScreenID.Playback, L("Singing Indicator"), L("Outer color"), L("The ring around that dot."))
        add("playback.singerLine", SettingsScreenID.Playback, L("Singing Indicator"), L("Line color"), L("The trail the dot leaves behind it, showing the pitch you have just sung."))
        heading("section.playback.verticalLine", SettingsScreenID.Playback, L("Vertical Line"))
        add("playback.playheadColor", SettingsScreenID.Playback, L("Vertical Line"), L("Color"), L("Sets the color of the vertical line the singing indicator runs along."))
        add("playback.playheadStyle", SettingsScreenID.Playback, L("Vertical Line"), L("Style"), L("“Line” draws one continuous line. “Dots” replaces it with a dot in the middle of every pitch."))
        add("playback.hideUnusedDots", SettingsScreenID.Playback, L("Vertical Line"), L("Hide dots in unused pitches"),
            L("Leaves a dot only on the pitches the repetition you're singing uses. The dots change to the next repetition's pitches as soon as its last note has finished."), { playheadIsDots })
        heading("section.playback.repetitions", SettingsScreenID.Playback, L("Repetitions"))
        add("playback.showRepetitions", SettingsScreenID.Playback, L("Repetitions"), L("Show repetition counter"), repetitionHelp)
        add("playback.repetitionPosition", SettingsScreenID.Playback, L("Repetitions"), L("Position"), repetitionHelp, { countsRepetitions })
        heading("section.playback.screen", SettingsScreenID.Playback, L("Screen"))
        add("playback.showTimeline", SettingsScreenID.Playback, L("Screen"), L("Timeline"),
            L("Shows a bar along the bottom of the playback screen that fills up as the exercise plays, so you can see how far through it you are."))
        add("playback.timelineColor", SettingsScreenID.Playback, L("Screen"), L("Timeline color"),
            L("Sets the color of the timeline, both while an exercise plays and on the screen the Review button opens."), { showsTimeline })
        heading("section.playback.templates", SettingsScreenID.Playback, L("Templates"))
        add("playback.saveTemplate", SettingsScreenID.Playback, L("Templates"), L("Save Current as Template"),
            L("Tap a template to switch to it, or tap the selected one to deselect it. While a template is selected, the settings on this screen are saved into it as you change them."))
        add("playback.exportTemplate", SettingsScreenID.Playback, title = L("Export Template"), help = templateFileHelp)
        add("playback.importTemplate", SettingsScreenID.Playback, title = L("Import Template"), help = templateFileHelp)

        val customNotesHelp = L("The lowest and highest notes you can comfortably sing. Exercises are transposed to fit between them.")
        heading("section.voice.range", SettingsScreenID.Voice, L("Vocal Range"))
        add("voice.range", SettingsScreenID.Voice, L("Vocal Range"), L("Vocal range"), L("Choose your voice type, or pick “Custom” to enter your own lowest and highest notes. The test below can fill this in for you."))
        add("voice.lowestNote", SettingsScreenID.Voice, L("Vocal Range"), L("Lowest note"), customNotesHelp, { hasCustomVocalRange })
        add("voice.highestNote", SettingsScreenID.Voice, L("Vocal Range"), L("Highest note"), customNotesHelp, { hasCustomVocalRange })
        add("voice.test", SettingsScreenID.Voice, L("Vocal Range"), L("Test Vocal Range"), L("Sing your lowest and highest notes and the app sets them as your custom vocal range above."))
        heading("section.voice.pitchDetection", SettingsScreenID.Voice, L("Pitch Detection"),
            L("How quickly your pitch line follows your voice. The slower choices wait a moment to see what comes next, so consonants and mouth sounds throw the line off less, and your score allows for the wait."))
        for (detection in PitchDetection.entries) add(pitchDetectionKey(detection), SettingsScreenID.Voice, L("Pitch Detection"), detection.title, detection.help)
        add("voice.pitchDetection.try", SettingsScreenID.Voice, L("Pitch Detection"), L("Try It Out"), PitchDetectionTrial.help)
        heading("section.voice.score", SettingsScreenID.Voice, L("Score Calculation"))
        add("voice.targetWindow", SettingsScreenID.Voice, L("Score Calculation"), L("Target window size"),
            L("How much of a note counts as hit when your score is worked out. At 100% the whole note counts, as it always has; lower, and only that share of the note's middle does, so you have to sing nearer the center of the pitch for it to count."))

        add("homeTab.customise", SettingsScreenID.HomeTab, title = L("Customize your Home tab"),
            help = L("Which categories the Home tab shows and the order they come in. The same screen opens by pressing and holding a category name on the Home tab."))
        heading("section.homeTab.recommendations", SettingsScreenID.HomeTab, L("Recommendations"))
        add("homeTab.asList", SettingsScreenID.HomeTab, L("Recommendations"), L("Show recommendations as list"),
            L("Lists the recommended exercises in the Home tab's “Recommended” category, one row each. Off, the category shows a single card instead, which plays them all as one queue."))
        add("homeTab.practiceGoal", SettingsScreenID.HomeTab, L("Recommendations"), L("Daily practice goal"),
            L("How long you mean to practice a day. The Home tab's “Recommended” category suggests exercises adding up to at least this long, pitched at your skill level and steering clear of the ones you've sung lately, above all the ones you've sung over and over. A day of the Home tab's “Time Spent Singing” is filled in and checked off once you have practiced this much."))
        add("homeTab.autoWhitelist", SettingsScreenID.HomeTab, L("Recommendations"), L("Automatically whitelisted exercises"),
            L("Which exercises are whitelisted for you: switching a group on whitelists everything in it, including what was already in your library, and switching it off takes them out again. Some bundled exercises are left out until you check them below: those in “Harmonies”, many of the scales, and the lip and tongue trills, which pitch detection struggles to follow. Exercises you check or uncheck yourself below are left as you left them."))
        add("homeTab.whitelist", SettingsScreenID.HomeTab, L("Recommendations"), L("Whitelisted exercises"),
            L("The exercises recommendations are picked from. The groups picked above are checked for you; tap an exercise to add or remove it yourself, which the groups then leave alone."))
        add("homeTab.difficultyRange", SettingsScreenID.HomeTab, L("Recommendations"), L("Difficulty range"),
            L("How hard the exercises the Home tab's “Recommended” category suggests may be. “Auto” works the range out from your skill level; tap to see it, or to set your own. Exercises without stars yet are suggested whatever the range."))
        add("homeTab.limitScales", SettingsScreenID.HomeTab, L("Recommendations"), L("Limit scales to 1/3"),
            L("At most a third of the exercises the Home tab's “Recommended” category suggests are from the “Scales” category. More scales are only added when there aren't enough other whitelisted exercises to reach your daily practice goal."))
        heading("section.homeTab.newForYou", SettingsScreenID.HomeTab, L("New for You"))
        add("homeTab.reloadNewForYou", SettingsScreenID.HomeTab, L("New for You"), L("Reload New for You"),
            L("Asks the community for its hottest exercises again and picks the Home tab's “New for You” from them. Otherwise they are only loaded once each time the app starts."))
        add("homeTab.newForYouCount", SettingsScreenID.HomeTab, L("New for You"), L("Number of exercises in New for You"),
            L("How many exercises the Home tab's “New for You” category lists, up to 25. They are the community's hottest exercises closest to your skill level."))

        add("difficultyRange.skillLevel", SettingsScreenID.DifficultyRange, null, L("Your skill level"),
            L("How hard an exercise you can handle, worked out from your scores and shown with the same stars as an exercise's difficulty. Recommendations are picked around it."))
        add("difficultyRange.auto", SettingsScreenID.DifficultyRange, null, L("Auto"),
            L("Works the range out from your skill level: up to one and a half stars harder than your level, with no limit on how easy. Turn it off to set your own. Either way, recommendations are picked around your skill level, or around the nearest difficulty in the range when your level is outside it."))
        add("difficultyRange.lowest", SettingsScreenID.DifficultyRange, null, L("Lowest difficulty"),
            L("The easiest an exercise the Home tab's “Recommended” category suggests may be. With “Auto” on there is no lower limit; turn it off to set one in half stars."))
        add("difficultyRange.highest", SettingsScreenID.DifficultyRange, null, L("Highest difficulty"),
            L("The hardest an exercise the Home tab's “Recommended” category suggests may be. With “Auto” on it is one and a half stars above your skill level; turn it off to set it yourself in half stars."))
        add("exercisesTab.customise", SettingsScreenID.ExercisesTab, title = L("Customize your Exercises tab"),
            help = L("Which categories the Exercises tab has, their names and the order they come in. The same screen opens by pressing and holding a category name on the Exercises tab."))
        heading("section.exercisesTab.favourites", SettingsScreenID.ExercisesTab, L("Favorites"))
        add("exercisesTab.markFavourites", SettingsScreenID.ExercisesTab, L("Favorites"), L("Mark favorites in Exercises tab"),
            L("Draws a star in front of the name of each favorite on the Exercises tab. Off, favorites look like any other exercise there."))
        add("exercisesTab.favouritesOnTop", SettingsScreenID.ExercisesTab, L("Favorites"), L("Show favorite exercises on top"),
            L("While the Exercises tab is in “Own Sorting”, each category lists its favorites above its other exercises. Off, favorites stay wherever you dragged them."), { FavouriteDisplay.marks })

        heading("section.backup.exercises", SettingsScreenID.Backup, L("Exercises"))
        add("backup.export", SettingsScreenID.Backup, L("Exercises"), L("Export Exercises"), L("Pick the exercises to save, then send the file, copy it, or save it to Files."))
        add("backup.import", SettingsScreenID.Backup, L("Exercises"), L("Import Exercises"), L("Choose a file, then pick which of its exercises to add to your library or update."))

        add("reset.scores", SettingsScreenID.Reset, title = L("Scores"), help = L("Delete the scores recorded for a single exercise, or wipe them all."))
        add("reset.settings", SettingsScreenID.Reset, title = L("Settings"), help = L("Put a single settings category — or every one of them — back to how the app started out."))
        add("reset.exercises", SettingsScreenID.Reset, title = L("Exercises"), help = L("Delete the exercises you made or downloaded, and undo your changes to the ones that came with the app."))
        add("reset.home", SettingsScreenID.Reset, title = L("Home"), help = L("Clear the Home tab's favorites, routines and recently played list."))
        add("reset.everything", SettingsScreenID.Reset, title = L("Delete Everything"),
            help = L("Puts the app back exactly as a new install finds it, every setting and the introduction included, and deletes what you have on the server too: the backup a new install would bring your library back from, your public profile, the exercises you shared and every like, download and score you sent. The only thing left is the ID your device was given, which lives outside the app."))
        heading("section.reset.scores", SettingsScreenID.ResetScores, L("Recorded Scores"))
        add("reset.scores.all", SettingsScreenID.ResetScores, title = L("Delete All Scores"),
            help = L("Deletes the scores of every exercise, including any left behind by exercises you have since deleted. The exercises themselves are kept."))
        heading("section.reset.categories", SettingsScreenID.ResetSettings, L("Categories"))
        for (category in ResettableSettings.entries) add(resetCategoryKey(category), SettingsScreenID.ResetSettings, L("Categories"), category.title, category.help)
        add("reset.settings.all", SettingsScreenID.ResetSettings, title = L("Reset All Settings"),
            help = L("Puts every category above back at once. Your exercises, scores and routines are untouched."))
        heading("section.reset.yourExercises", SettingsScreenID.ResetExercises, L("Your Exercises"))
        add("reset.exercises.own", SettingsScreenID.ResetExercises, L("Your Exercises"), L("Delete Own Exercises"),
            L("Deletes every exercise you created yourself, with its MIDI pattern and scores. Exercises that came with the app or from the Community tab are kept."))
        add("reset.exercises.downloaded", SettingsScreenID.ResetExercises, L("Your Exercises"), L("Delete Downloaded Exercises"),
            L("Deletes every exercise you downloaded from the Community tab, with its MIDI pattern and scores. Your own exercises and the ones that came with the app are kept."))
        heading("section.reset.bundledExercises", SettingsScreenID.ResetExercises, L("Bundled Exercises"))
        add("reset.exercises.bundled", SettingsScreenID.ResetExercises, L("Bundled Exercises"), L("Revert All Bundled Exercises"),
            L("Puts every exercise that came with the app back to how it shipped, bringing back any you deleted."))
        add("reset.home.favourites", SettingsScreenID.ResetHome, title = L("Clear Favorites"), help = L("Empties the Home tab's “Favorites” list. The exercises in it are kept."))
        add("reset.home.routines", SettingsScreenID.ResetHome, title = L("Delete Routines"), help = L("Deletes every routine you assembled. The exercises they were made of are kept."))
        add("reset.home.recent", SettingsScreenID.ResetHome, title = L("Clear Recently Played"),
            help = L("Forgets what you played and when, emptying the Home tab's “Recent” list and the order “Recommended” picks by."))
        add("reset.home.practice", SettingsScreenID.ResetHome, title = L("Clear Practice Time"),
            help = L("Forgets how long you practiced on each day, emptying the Home tab's “Time Spent Singing”."))
        add("reset.home.lessons", SettingsScreenID.ResetHome, title = L("Clear Finished Lessons"),
            help = L("Marks every book lesson as unfinished again, so the Home tab's “Book Lessons” recommends from the first lesson."))

        heading("section.language.app", SettingsScreenID.Language, L("App Language"))
        add("language.automatic", SettingsScreenID.Language, L("App Language"), automaticLanguageTitle(LanguageManager.deviceLanguage),
            L("Shows the app in the language your device is set to, or in English if the app isn't available in that language. When you change your device's language, the app changes with it."))
        for (language in AppLanguage.entries) add(languageKey(language), SettingsScreenID.Language, L("App Language"), language.nativeName, language.englishName)

        add("feedback.type", SettingsScreenID.Feedback, title = L("Type"),
            help = L("What the message is: something that's broken, something you'd like added, what you make of the app, or something you'd like to know."))
        add("feedback.location", SettingsScreenID.Feedback, title = L("Where in the app"), help = L("Optional. The tab your message is about, so it's clear where to look."))
        add("feedback.message", SettingsScreenID.Feedback, title = L("Message"), help = L("What you would like to say. The more exactly you describe it, the more can be done about it."))
        add("feedback.email", SettingsScreenID.Feedback, title = L("Email"), help = L("Only needed if you'd like an answer, and required for a question, which can't be answered without it."))
        add("feedback.send", SettingsScreenID.Feedback, title = L("Send"),
            help = L("Sends your message straight to the developer. It stays grayed out until the type and the message are filled in, and for a question until there's an address to answer."))
        return list
    }
}

/** A search result tapped: the setting to scroll to and flash once its screen is up. */
object SettingsSearch {
    var pending by mutableStateOf<String?>(null)
    var flashing by mutableStateOf<String?>(null)
}
