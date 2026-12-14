package net.youcansing.learn2sing.settings

import android.content.Context
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.home.BookLessonProgress
import net.youcansing.learn2sing.home.RecommendationQueue
import net.youcansing.learn2sing.i18n.LanguageChoice
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.profile.AccountBlock
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.profile.ProfilePictureStore
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.profile.UserProfile
import net.youcansing.learn2sing.progress.PracticeSession
import net.youcansing.learn2sing.progress.SkillLevelStore
import net.youcansing.learn2sing.screens.playback.MicrophoneNoticeState
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.visuals.VisualTemplateStore
import java.io.File

/**
 * Settings ▸ Reset ▸ Delete Everything: puts the app back to what a new install finds,
 * and takes down everything this user has on the server — the profile backup a reinstall
 * would restore it all from, the public profile, every exercise they shared, and every
 * like, download and play they ever posted.
 *
 * What is left afterwards is what a new install has after its first launch. The
 * exceptions are what the app cannot or must not undo: the device id, a block the server
 * has put on it, and the record of server deletions still owed.
 */
object DeleteEverything {
    /** The parts of the server's side that are retried until they go through, so a wipe
     *  made offline finishes at a later launch. The backup isn't one of them: when it
     *  can't be deleted, the wiped profile is uploaded over it instead. */
    private enum class ServerPart(val raw: String) { SharedExercises("sharedExercises"), Events("events"), PublicProfile("publicProfile") }

    private const val pendingPartsKey = "pendingServerWipeParts"
    /** Where older builds wrote down that the server's side was owed, all of it at once. */
    private const val legacyPendingKey = "pendingServerWipe"
    private const val legacyPendingExercisesKey = "pendingServerWipeExercises"

    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private var owed: Set<ServerPart>
        get() {
            Defaults.stringList(pendingPartsKey)?.let { parts ->
                return parts.mapNotNull { raw -> ServerPart.entries.firstOrNull { it.raw == raw } }.toSet()
            }
            return if (Defaults.bool(legacyPendingKey) == true) ServerPart.entries.toSet() else emptySet()
        }
        set(value) {
            Defaults.remove(legacyPendingKey)
            Defaults.remove(legacyPendingExercisesKey)
            if (value.isEmpty()) Defaults.remove(pendingPartsKey)
            else Defaults.setStringList(pendingPartsKey, value.map { it.raw }.sorted())
        }

    /** Whether a wipe still owes the server the exercises this user shared. Community
     *  sync holds its exercise uploads back meanwhile. */
    val isTakingDownSharedExercises: Boolean get() = ServerPart.SharedExercises in owed

    /** A public profile posted since the wipe, under the same id, has replaced the one it
     *  couldn't take down — and deleting it later would take the new one with it. */
    fun publicProfileReplaced() {
        if (ServerPart.PublicProfile !in owed) return
        owed = owed - ServerPart.PublicProfile
    }

    /**
     * Wipes everything, server first. What the server side can't get through is left
     * marked, and `finishPendingWipe` picks it up at the next launch. Uploads are held
     * back across the whole thing: one landing mid-wipe would put back the very records
     * being deleted.
     */
    suspend fun run() {
        ProfileSync.suspendUploads()
        CommunitySync.suspendUploads()
        owed = ServerPart.entries.toSet()

        // First: the record a reinstall would otherwise restore the whole library from.
        val backupDeleted = ProfileSync.deleteBackup()
        takeDownOwedParts()
        wipeDevice()

        ProfileSync.resumeUploads(backupDeleted)
        CommunitySync.resumeUploads()
        CommunitySync.refreshAfterWipe()
    }

    /** Finishes a wipe whose server calls didn't get through, at the launches after the
     *  one that made it. Runs before either sync starts. */
    suspend fun finishPendingWipe() {
        if (owed.isEmpty()) return
        takeDownOwedParts()
    }

    /** Asks the server for each part still owed, each on its own, and crosses off the
     *  ones it took. */
    private suspend fun takeDownOwedParts() {
        for (part in ServerPart.entries) {
            if (part !in owed) continue
            val done = when (part) {
                ServerPart.SharedExercises -> CommunitySync.deleteAllSharedExercises()
                ServerPart.Events -> CommunitySync.deleteAllEvents()
                ServerPart.PublicProfile -> CommunitySync.deletePublicProfile()
            }
            if (done) owed = owed - part
        }
    }

    /**
     * Everything the device holds, gone and then set up again the way a first launch sets
     * it up. Not key by key: whatever is stored and not on the short list in `survives`
     * goes, so a setting added later is wiped without anyone having to remember it here.
     */
    private fun wipeDevice() {
        VisualTemplateStore.deselect()
        LanguageManager.choose(LanguageChoice.Automatic)
        RecommendationQueue.forget()
        BookLessonProgress.clear()
        BlockedUsers.forget()
        ProfilePictureStore.removePicture()
        CommunitySync.forgetLocalState()
        net.youcansing.learn2sing.screens.ReviewPrompt.forget()
        net.youcansing.learn2sing.screens.CancellationFeedback.forget()
        PracticeSession.forget()
        MicrophoneNoticeState.wasShownThisLaunch = false

        removeStoredState()

        // The theme and the language are gone by now, so the library and the look come
        // back for the appearance the device is in.
        ExerciseStore.resetToFirstLaunch()
        VisualTemplateStore.resetToFirstLaunch()
        OrientationLock.applyCurrent()
        net.youcansing.learn2sing.screens.AppUsageTime.restart()
        SkillLevelStore.forget()
        // Bar a block, which is the server's doing rather than the user's data.
        AccountBlock.rewrite()
    }

    /** Everything stored on the device but what `survives`: every key in the store, every
     *  file in the app's files (the profile, the picture) and cache folders. */
    private fun removeStoredState() {
        val cachedPatterns = CommunitySync.cachedPatternKeys
        for (key in Defaults.keys()) {
            if (!survives(key) && key !in cachedPatterns) Defaults.remove(key)
        }
        // Through its owner first, which also drops what it has cached of it.
        UserProfile.deleteFile()
        if (::appContext.isInitialized) {
            // The store's own file is what the keys above were removed from.
            appContext.filesDir.listFiles()?.forEach { file ->
                if (file.name != "defaults.json" && file.name != "defaults.json.tmp") file.deleteRecursively()
            }
            appContext.cacheDir.listFiles()?.forEach(File::deleteRecursively)
        }
    }

    /** What a wipe leaves in the store besides the community's cached patterns: the
     *  server deletions still owed, and that the profile backup and the picture have been
     *  looked for on the server — cleared, the next launch would look again, and could
     *  bring back the very backup or picture whose deletion hasn't got through yet. */
    private fun survives(key: String): Boolean = key in setOf(
        pendingPartsKey, legacyPendingKey, legacyPendingExercisesKey,
        ProfileSync.restoredKey, ProfilePictureStore.restoreCheckedKey,
    )
}
