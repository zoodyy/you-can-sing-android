package net.youcansing.learn2sing.screens

import net.youcansing.learn2sing.ui.Route
import java.util.UUID

/** The screens the exercise tabs push — the iOS app's `ExerciseRoute`. */
sealed interface ExerciseRoute : Route {
    /** The intro/description screen shown before playback. */
    data class Play(val id: UUID) : ExerciseRoute
    /** The note-scrolling playback screen. */
    data class Playback(val id: UUID) : ExerciseRoute
    data class Settings(val id: UUID) : ExerciseRoute
    data class Edit(val id: UUID) : ExerciseRoute
    /** A community uploader's profile, by public user id and the name to title it with. */
    data class User(val id: String, val name: String) : ExerciseRoute
    data object EditCategories : ExerciseRoute
    data class Routine(val id: UUID) : ExerciseRoute
    data class RoutineIntro(val id: UUID) : ExerciseRoute
    data class RoutinePicker(val id: UUID) : ExerciseRoute
    data class RoutinePlay(val id: UUID, val index: Int) : ExerciseRoute
    data class RoutinePlayback(val id: UUID, val index: Int) : ExerciseRoute
    data object RecommendationIntro : ExerciseRoute
    data class RecommendationPlay(val index: Int) : ExerciseRoute
    data class RecommendationPlayback(val index: Int) : ExerciseRoute
    data object HomeTabSettings : ExerciseRoute
    data object RecommendationWhitelist : ExerciseRoute
    /** Settings ▸ Home Tab ▸ Difficulty Range, opened from the recommendation queue. */
    data object RecommendationDifficulty : ExerciseRoute
    /** The Time Spent Singing screen a double tap on the Home calendar opens. */
    data object PracticeHistory : ExerciseRoute
    data class CommunityPlay(val id: UUID) : ExerciseRoute
    data class CommunityPlayback(val id: UUID) : ExerciseRoute
    data object BookLessons : ExerciseRoute
    data class BookLesson(val ids: List<String>, val index: Int) : ExerciseRoute
}

data object HomeRoot : Route
data object ExercisesRoot : Route
data object CommunityRoot : Route
data object SettingsRoot : Route
