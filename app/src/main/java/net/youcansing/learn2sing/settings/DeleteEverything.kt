package net.youcansing.learn2sing.settings

import net.youcansing.learn2sing.audio.CustomInstrumentStore
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.home.BookLessonProgress
import net.youcansing.learn2sing.home.RecommendationQueue
import net.youcansing.learn2sing.profile.AccountBlock
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.profile.ProfilePictureStore
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.profile.UserProfile
import net.youcansing.learn2sing.progress.PracticeLog
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.progress.SkillLevelStore
import net.youcansing.learn2sing.store.ExerciseStore

/**
 * Settings ▸ Reset ▸ Delete Everything: takes everything this user ever put on the server
 * down, then wipes the device back to a fresh install. A server deletion that fails is
 * retried at the next launch (see `finishPendingWipe`).
 */
object DeleteEverything {
    private const val pendingKey = "pendingServerWipe"
    private const val legacyPendingExercisesKey = "pendingServerWipeExercises"

    val isServerWipePending: Boolean get() = Defaults.bool(pendingKey) ?: false

    suspend fun run() {
        ProfileSync.suspendUploads()
        CommunitySync.suspendUploads()
        Defaults.set(pendingKey, true)
        deleteFromServer()
        wipeDevice()
        ProfileSync.resumeUploads()
        CommunitySync.resumeUploads()
    }

    suspend fun finishPendingWipe() {
        if (!isServerWipePending) return
        deleteFromServer()
    }

    private suspend fun deleteFromServer() {
        val backup = ProfileSync.deleteBackup()
        val shared = CommunitySync.deleteAllSharedExercises()
        val events = CommunitySync.deleteAllEvents()
        val profile = CommunitySync.deletePublicProfile()
        if (backup && shared && events && profile) {
            Defaults.remove(pendingKey)
            Defaults.remove(legacyPendingExercisesKey)
        }
    }

    private fun wipeDevice() {
        ExerciseStore.deleteOwnExercises()
        ExerciseStore.deleteDownloadedExercises()
        ExerciseStore.revertAllBundled()
        ScoreHistory.deleteAll()
        PracticeLog.deleteAll()
        ExerciseStore.clearFavourites()
        ExerciseStore.clearRoutines()
        ExerciseStore.clearPlayHistory()
        RecommendationQueue.forget()
        BookLessonProgress.clear()
        ResettableSettings.entries.forEach { it.reset() }
        CustomInstrumentStore.deleteAll()
        UserProfile.deleteFile()
        BlockedUsers.forget()
        AccountBlock.rewrite()
        ProfilePictureStore.removePicture()
        CommunitySync.forgetLocalState()
        SkillLevelStore.recompute()
    }
}
