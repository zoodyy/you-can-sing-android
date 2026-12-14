package net.youcansing.learn2sing.settings

import kotlinx.coroutines.launch
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.home.NewForYouFeed
import net.youcansing.learn2sing.i18n.AppLanguage
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.model.AutoMicDelay
import net.youcansing.learn2sing.model.FavouriteDisplay
import net.youcansing.learn2sing.model.Instrument
import net.youcansing.learn2sing.model.PitchDetection
import net.youcansing.learn2sing.model.RecommendedExercises
import net.youcansing.learn2sing.model.ScoreTargetWindow
import net.youcansing.learn2sing.model.VocalRange
import net.youcansing.learn2sing.model.microphoneDelayKey
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.profile.UserProfile
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.visuals.AppTheme
import net.youcansing.learn2sing.visuals.MenuVisualKeys
import net.youcansing.learn2sing.visuals.VisualKeys
import net.youcansing.learn2sing.visuals.VisualTemplateStore

/** The groups of settings Settings ▸ Reset ▸ Settings can put back one at a time. */
enum class ResettableSettings {
    Profile, Audio, Voice, Visuals, HomeTab, ExercisesTab, Language;

    val title: String
        get() = when (this) {
            Profile -> L("Profile")
            Audio -> L("Audio")
            Voice -> L("Voice")
            Visuals -> L("Visuals")
            HomeTab -> L("Home Tab")
            ExercisesTab -> L("Exercises Tab")
            Language -> L("Language")
        }

    val help: String
        get() = when (this) {
            Profile -> L("Clears the username you chose and deletes your public profile, so the name is free for someone else to take. Your device ID and your exercises are kept.")
            Audio -> L("Puts the instrument, the playback and recording devices and the microphone delay back to their starting values.")
            Visuals -> L("Puts the theme, the orientation lock and the look of the menus and the playback screen back to how they started out. Templates you saved are deleted, and the app's own two come back as they started out.")
            Voice -> L("Clears your vocal range, including the custom lowest and highest notes, puts the target window back to the whole note, and sets pitch detection back to the balanced one.")
            HomeTab -> L("Puts the daily practice goal, the difficulty range and the number of exercises in “New for You” back, and returns the whitelist to how it started out, dropping the exercises you checked or unchecked yourself. The categories the tab shows and the order they come in are left as you arranged them.")
            ExercisesTab -> L("Marks your favorites on the Exercises tab with a star again and puts them back at the top of their categories. Your categories and the order you sorted the tab in are left as they are.")
            Language -> L("Puts the app's language back to “Automatic”, which follows the language your device is set to.")
        }

    fun reset() {
        when (this) {
            Profile -> {
                UserProfile.load().copy(username = "").save()
                AppScope.launch { CommunitySync.deletePublicProfile() }
                ProfileSync.scheduleUpload()
            }
            // The automatic recogniser's flag and the recent runs the delay is averaged
            // from go with the delay they were about.
            Audio -> listOf(AudioRouteManager.speakerKey, AudioRouteManager.micKey, microphoneDelayKey,
                AutoMicDelay.enabledKey, AutoMicDelay.establishedKey, AutoMicDelay.historyKey,
                Instrument.storageKey, net.youcansing.learn2sing.audio.ScoreSounds.enabledKey)
                .forEach { Defaults.remove(it) }
            Visuals -> {
                VisualTemplateStore.deselect()
                (listOf(AppTheme.storageKey, OrientationLock.storageKey, MenuVisualKeys.exercisePreviewColor) + VisualKeys.all)
                    .forEach { Defaults.remove(it) }
                OrientationLock.applyCurrent()
                VisualTemplateStore.resetToBundled()
            }
            Voice -> listOf(VocalRange.storageKey, VocalRange.customLowKey, VocalRange.customHighKey,
                ScoreTargetWindow.storageKey, PitchDetection.storageKey).forEach { Defaults.remove(it) }
            HomeTab -> {
                Defaults.remove(RecommendedExercises.minutesKey)
                Defaults.remove(RecommendedExercises.asListKey)
                Defaults.remove(RecommendedExercises.limitScalesKey)
                Defaults.remove(net.youcansing.learn2sing.model.RecommendationDifficulty.autoKey)
                Defaults.remove(net.youcansing.learn2sing.model.RecommendationDifficulty.lowestKey)
                Defaults.remove(net.youcansing.learn2sing.model.RecommendationDifficulty.highestKey)
                Defaults.remove(NewForYouFeed.countKey)
                ExerciseStore.resetRecommendationWhitelist()
            }
            ExercisesTab -> {
                Defaults.remove(FavouriteDisplay.marksKey)
                Defaults.remove(FavouriteDisplay.onTopKey)
            }
            Language -> {
                // Automatic is the default, and choosing it removes the stored value.
                LanguageManager.choose(net.youcansing.learn2sing.i18n.LanguageChoice.Automatic)
                Defaults.remove(LanguageManager.storageKey)
            }
        }
    }
}
