package net.youcansing.learn2sing.profile

import android.content.Context
import kotlinx.serialization.Serializable
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.community.CommunityFeed
import net.youcansing.learn2sing.community.CommunitySort
import net.youcansing.learn2sing.community.DeviceIdentifier
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.PrettyJson
import net.youcansing.learn2sing.core.sortedKeys
import net.youcansing.learn2sing.home.NewForYouFeed
import net.youcansing.learn2sing.model.AutoMicDelay
import net.youcansing.learn2sing.model.ExerciseBundle
import net.youcansing.learn2sing.model.ExerciseOrigin
import net.youcansing.learn2sing.model.ExerciseSort
import net.youcansing.learn2sing.model.ExerciseTimestamps
import net.youcansing.learn2sing.model.FavouriteDisplay
import net.youcansing.learn2sing.model.Instrument
import net.youcansing.learn2sing.model.PitchDetection
import net.youcansing.learn2sing.model.RecommendationDifficulty
import net.youcansing.learn2sing.model.RecommendedExercises
import net.youcansing.learn2sing.model.Routine
import net.youcansing.learn2sing.model.ScoreTargetWindow
import net.youcansing.learn2sing.model.UUIDSerializer
import net.youcansing.learn2sing.model.VocalRange
import net.youcansing.learn2sing.model.microphoneDelayKey
import net.youcansing.learn2sing.settings.OrientationLock
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.visuals.AppTheme
import net.youcansing.learn2sing.visuals.MenuVisualDefaults
import net.youcansing.learn2sing.visuals.MenuVisualKeys
import net.youcansing.learn2sing.visuals.VisualTemplate
import net.youcansing.learn2sing.visuals.VisualTemplateStore
import net.youcansing.learn2sing.core.parseUUID
import java.io.File
import java.util.UUID

/** One user this user has blocked: the public id the block matches on, and the name they
 *  had when blocked. */
@Serializable
data class BlockedUser(val id: String, val name: String)

/**
 * The user's profile, persisted as JSON in the app's files directory. The same document,
 * with the library and settings filled in, is what ProfileSync uploads as the private
 * backup — in the shape the iOS app writes, field for field.
 */
@Serializable
data class UserProfile(
    val username: String = "",
    val deviceID: String = "",
    val profileDescription: String? = null,
    val joinDatePublic: Boolean? = null,
    val joinedAt: Double? = null,
    val exercises: ExerciseBundle? = null,
    val likedExercises: List<String>? = null,
    val downloadedExercises: List<String>? = null,
    val routines: List<Routine>? = null,
    val favourites: List<@Serializable(with = UUIDSerializer::class) UUID>? = null,
    /** Every exercise's scores, `[t₀, s₀, t₁, s₁, …]`, keyed by exercise UUID string. */
    val scores: Map<String, List<Long>>? = null,
    /** Where the runs in `scores` were started from, under the same exercise UUID
     *  strings: each run's second to the place (see `RunSource`). For the developer's
     *  statistics; read leniently, so kept as raw JSON. */
    val scoreSources: kotlinx.serialization.json.JsonElement? = null,
    /** `[d₀, s₀, d₁, s₁, …]` — the time spent singing per day. */
    val practice: List<Long>? = null,
    /** The same for the time spent on the screens around the runs (see `PracticeSession`). */
    val practiceNonPlayback: List<Long>? = null,
    val settings: UserSettings? = null,
    val skillLevel: Double? = null,
    val exerciseDates: Map<String, ExerciseTimestamps>? = null,
    val finishedLessons: List<String>? = null,
    val blockedUntil: Double? = null,
    val blockedUsers: List<BlockedUser>? = null,
    /** The country the phone is set to, as its two-letter code: a setting, not a
     *  location. Read afresh each time and never restored. */
    val country: String? = null,
    /** The row checked in Settings ▸ Language: "automatic" or a language code. Only a
     *  report: never read back, so a reinstall comes up on Automatic. */
    val selectedLanguage: String? = null,
    /** The language the phone is set to, whether or not the app has it ("de-DE"). */
    val phoneLanguage: String? = null,
    /** The device the last exercise was heard through (see `ExerciseSpeaker`). */
    val lastExerciseSpeaker: net.youcansing.learn2sing.audio.ExerciseSpeaker? = null,
    /** true on an install that only ever runs under test, absent everywhere else. */
    val testAccount: Boolean? = null,
    /** How the introduction went the time it opened by itself (see
     *  `IntroTutorialRecord`). Restored with the scores; raw JSON, read leniently. */
    val introTutorial: kotlinx.serialization.json.JsonElement? = null,
) {
    fun jsonData(): String = PrettyJson.encodeToString(
        kotlinx.serialization.json.JsonElement.serializer(),
        sortedKeys(AppJson.encodeToJsonElement(serializer(), this)))

    fun save() {
        val data = jsonData()
        synchronized(lock) {
            writes += 1
            writeFile(data)
            cached = writes to this.copy(deviceID = DeviceIdentifier.uuidString)
        }
    }

    /** Saves only if nothing has written the file since it was read with `seen` writes. */
    fun saveUnlessWrittenSince(seen: Int): Boolean {
        val data = jsonData()
        synchronized(lock) {
            if (writes != seen) return false
            writeFile(data)
            cached = writes to this.copy(deviceID = DeviceIdentifier.uuidString)
            return true
        }
    }

    companion object {
        private val lock = Any()
        private var writes = 0
        private lateinit var file: File
        private var cachedUsername: Pair<Int, String>? = null

        fun init(context: Context) {
            file = File(context.filesDir, "profile.json")
        }

        private fun writeFile(data: String) {
            val temp = File(file.parentFile, "profile.json.tmp")
            temp.writeText(data)
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        }

        fun load(): UserProfile = loadCountingWrites().first

        /** The last profile read or written, with the write count it is current for —
         *  the document holds the whole library, so it is decoded once, not per call. */
        private var cached: Pair<Int, UserProfile>? = null

        fun loadCountingWrites(): Pair<UserProfile, Int> {
            synchronized(lock) { cached?.let { if (it.first == writes) return it.second to writes } }
            val (text, count) = synchronized(lock) {
                (if (file.exists()) runCatching { file.readText() }.getOrNull() else null) to writes
            }
            val profile = (text?.let { runCatching { AppJson.decodeFromString(serializer(), it) }.getOrNull() } ?: UserProfile())
                .copy(deviceID = DeviceIdentifier.uuidString)
            synchronized(lock) { if (writes == count) cached = count to profile }
            return profile to count
        }

        /** This user's public name, or "" while they have none. */
        val currentUsername: String
            get() {
                val count = synchronized(lock) { writes }
                cachedUsername?.let { if (it.first == count) return it.second }
                val name = load().username
                cachedUsername = count to name
                return name
            }

        fun deleteFile() {
            synchronized(lock) {
                writes += 1
                file.delete()
                cached = null
            }
        }
    }
}

/**
 * Every setting that rides along in the profile, read from and written back to the very
 * keys its screen binds to — so a restored setting is indistinguishable from one picked
 * on the device. The language, the Home tab's arrangement and uploaded instruments stay
 * behind, as on iOS.
 */
@Serializable
data class UserSettings(
    val speaker: String? = null,
    val microphone: String? = null,
    val microphoneDelayMs: Double? = null,
    val automaticMicrophoneDelay: Boolean? = null,
    val instrument: String? = null,
    /** Whether the score screen plays its ticks, landing and fanfare. */
    val scoreSounds: Boolean? = null,
    val theme: String? = null,
    val orientationLock: String? = null,
    val exercisePreviewColor: String? = null,
    val playbackVisuals: VisualTemplate? = null,
    val visualTemplates: List<VisualTemplate>? = null,
    val selectedVisualTemplate: String? = null,
    val vocalRange: String? = null,
    val vocalRangeCustomLow: Int? = null,
    val vocalRangeCustomHigh: Int? = null,
    val scoreTargetWindow: Int? = null,
    val pitchDetection: String? = null,
    val recommendedPracticeMinutes: Int? = null,
    val recommendationsAsList: Boolean? = null,
    val recommendationsLimitScales: Boolean? = null,
    /** How hard what Recommended suggests may be: Auto, and the ends of the range the
     *  singer set themselves (absent until Auto was first switched off). */
    val recommendationDifficultyAuto: Boolean? = null,
    val recommendationDifficultyLowest: Int? = null,
    val recommendationDifficultyHighest: Int? = null,
    val recommendationAutoWhitelist: List<String>? = null,
    val recommendationWhitelist: List<@Serializable(with = UUIDSerializer::class) UUID>? = null,
    /** Which defaults that whitelist was written under (`bundledOffWhitelistVersion`);
     *  absent from profiles written before it existed, which had version 1. */
    val recommendationWhitelistDefaults: Int? = null,
    val newForYouCount: Int? = null,
    val communitySort: String? = null,
    val communitySortReversed: Boolean? = null,
    val exercisesSort: String? = null,
    val exercisesSortReversed: Boolean? = null,
    val exercisesSortIgnoresCategories: Boolean? = null,
    val exercisesMarkFavourites: Boolean? = null,
    val exercisesFavouritesOnTop: Boolean? = null,
) {
    /** Puts these settings back on this device. */
    fun apply() {
        val d = Defaults
        speaker?.let { d.set(AudioRouteManager.speakerKey, it) }
        microphone?.let { d.set(AudioRouteManager.micKey, it) }
        // The numbers are held to the ranges their controls offer: a profile is a
        // document like any other.
        microphoneDelayMs?.let { if (it.isFinite()) d.set(microphoneDelayKey, it.coerceIn(AutoMicDelay.settingRange)) }
        automaticMicrophoneDelay?.let { d.set(AutoMicDelay.enabledKey, it) }
        // Only an instrument the app has: earlier versions also let the user upload a
        // sound of their own ("custom:<id>"), which no longer exists, so a profile
        // naming one leaves the instrument this device is on alone.
        instrument?.let { if (Instrument.from(it) != null) d.set(Instrument.storageKey, it) }
        scoreSounds?.let { d.set(net.youcansing.learn2sing.audio.ScoreSounds.enabledKey, it) }
        theme?.let { d.set(AppTheme.storageKey, it) }
        orientationLock?.let {
            d.set(OrientationLock.storageKey, it)
            OrientationLock.applyCurrent()
        }
        exercisePreviewColor?.let { d.set(MenuVisualKeys.exercisePreviewColor, it) }
        playbackVisuals?.apply()
        visualTemplates?.let { VisualTemplateStore.restore(it, parseUUID(selectedVisualTemplate)) }
        vocalRange?.let { d.set(VocalRange.storageKey, it) }
        vocalRangeCustomLow?.let { d.set(VocalRange.customLowKey, it.coerceIn(net.youcansing.learn2sing.model.loPitch, net.youcansing.learn2sing.model.hiPitch)) }
        vocalRangeCustomHigh?.let { d.set(VocalRange.customHighKey, it.coerceIn(net.youcansing.learn2sing.model.loPitch, net.youcansing.learn2sing.model.hiPitch)) }
        scoreTargetWindow?.let { d.set(ScoreTargetWindow.storageKey, ScoreTargetWindow.clamped(it)) }
        pitchDetection?.let { if (PitchDetection.from(it) != null) d.set(PitchDetection.storageKey, it) }
        recommendedPracticeMinutes?.let { d.set(RecommendedExercises.minutesKey, it.coerceIn(RecommendedExercises.minutesRange)) }
        recommendationsAsList?.let { d.set(RecommendedExercises.asListKey, it) }
        recommendationsLimitScales?.let { d.set(RecommendedExercises.limitScalesKey, it) }
        recommendationDifficultyAuto?.let { d.set(RecommendationDifficulty.autoKey, it) }
        // Both ends or neither, put on the steps the steppers move in.
        if (recommendationDifficultyLowest != null && recommendationDifficultyHighest != null) {
            val (low, high) = RecommendationDifficulty.sanitized(recommendationDifficultyLowest.toDouble(), recommendationDifficultyHighest.toDouble())
            d.set(RecommendationDifficulty.lowestKey, low)
            d.set(RecommendationDifficulty.highestKey, high)
        }
        // The groups first: the whitelist restored after them is read as what the user
        // picked out from what those groups whitelist.
        recommendationAutoWhitelist?.let {
            ExerciseStore.updateAutoWhitelistOrigins(it.mapNotNull { raw -> ExerciseOrigin.from(raw) }.toSet())
        }
        recommendationWhitelist?.let { ExerciseStore.restoreRecommendationWhitelist(it.toSet(), recommendationWhitelistDefaults ?: 1) }
        newForYouCount?.let { d.set(NewForYouFeed.countKey, NewForYouFeed.clamped(it)) }
        communitySort?.let { d.set(CommunityFeed.sortKey, it) }
        communitySortReversed?.let { d.set(CommunityFeed.reversedKey, it) }
        exercisesSort?.let { d.set(ExerciseSort.storageKey, it) }
        exercisesSortReversed?.let { d.set(ExerciseSort.reversedKey, it) }
        exercisesSortIgnoresCategories?.let { d.set(ExerciseSort.ignoresCategoriesKey, it) }
        exercisesMarkFavourites?.let { d.set(FavouriteDisplay.marksKey, it) }
        exercisesFavouritesOnTop?.let { d.set(FavouriteDisplay.onTopKey, it) }
    }

    companion object {
        private val playbackVisualsID = UUID.fromString("00000000-0000-0000-0000-000000000000")

        fun capturingCurrent(): UserSettings {
            val d = Defaults
            val custom = VocalRange.customRange
            return UserSettings(
                speaker = d.string(AudioRouteManager.speakerKey) ?: AudioRouteManager.automatic,
                microphone = d.string(AudioRouteManager.micKey) ?: AudioRouteManager.builtInMic,
                microphoneDelayMs = d.double(microphoneDelayKey) ?: 0.0,
                automaticMicrophoneDelay = AutoMicDelay.isEnabled,
                instrument = d.string(Instrument.storageKey) ?: Instrument.Piano.raw,
                scoreSounds = net.youcansing.learn2sing.audio.ScoreSounds.isEnabled,
                theme = d.string(AppTheme.storageKey) ?: AppTheme.System.raw,
                orientationLock = d.string(OrientationLock.storageKey) ?: OrientationLock.None.raw,
                exercisePreviewColor = d.string(MenuVisualKeys.exercisePreviewColor) ?: MenuVisualDefaults.exercisePreviewColor,
                playbackVisuals = VisualTemplate.capturingCurrent("").copy(id = playbackVisualsID),
                visualTemplates = VisualTemplateStore.stored,
                selectedVisualTemplate = d.string(VisualTemplateStore.selectionKey),
                vocalRange = d.string(VocalRange.storageKey) ?: "",
                vocalRangeCustomLow = custom.first,
                vocalRangeCustomHigh = custom.second,
                scoreTargetWindow = ScoreTargetWindow.percent,
                pitchDetection = PitchDetection.current.raw,
                recommendedPracticeMinutes = RecommendedExercises.minutes,
                recommendationsAsList = d.bool(RecommendedExercises.asListKey) ?: RecommendedExercises.defaultAsList,
                recommendationsLimitScales = d.bool(RecommendedExercises.limitScalesKey) ?: RecommendedExercises.defaultLimitScales,
                recommendationDifficultyAuto = d.bool(RecommendationDifficulty.autoKey) ?: RecommendationDifficulty.defaultAuto,
                recommendationDifficultyLowest = d.int(RecommendationDifficulty.lowestKey),
                recommendationDifficultyHighest = d.int(RecommendationDifficulty.highestKey),
                recommendationAutoWhitelist = ExerciseStore.autoWhitelistOrigins.map { it.raw }.sorted(),
                recommendationWhitelist = ExerciseStore.recommendationWhitelist.sortedBy { it.toString().uppercase() },
                recommendationWhitelistDefaults = ExerciseStore.bundledOffWhitelistVersion,
                newForYouCount = NewForYouFeed.count,
                communitySort = d.string(CommunityFeed.sortKey) ?: CommunitySort.Hot.raw,
                communitySortReversed = d.bool(CommunityFeed.reversedKey) ?: false,
                exercisesSort = d.string(ExerciseSort.storageKey) ?: ExerciseSort.Own.raw,
                exercisesSortReversed = d.bool(ExerciseSort.reversedKey) ?: false,
                exercisesSortIgnoresCategories = d.bool(ExerciseSort.ignoresCategoriesKey) ?: false,
                exercisesMarkFavourites = FavouriteDisplay.marks,
                exercisesFavouritesOnTop = FavouriteDisplay.onTop,
            )
        }
    }
}
