package net.youcansing.learn2sing

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.audio.SampleCache
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.DeviceIdentifier
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.MicrophonePermission
import net.youcansing.learn2sing.home.BookLessonLibrary
import net.youcansing.learn2sing.home.BookLessonProgress
import net.youcansing.learn2sing.home.RecommendationQueue
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.profile.AccountBlock
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.profile.ProfilePictureStore
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.profile.UserProfile
import net.youcansing.learn2sing.progress.SkillLevelStore
import net.youcansing.learn2sing.screens.playback.RoundedTypeface
import net.youcansing.learn2sing.settings.DeleteEverything
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.visuals.VisualTemplateStore

/** Brings the stores up in the order the iOS app's launch does, then starts the syncs. */
class L2SApplication : Application() {
    /** The profile records the phone's country and language, and a change of either can
     *  reach the running app; Automatic follows a new device language. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        LanguageManager.refreshDeviceLanguage()
        ProfileSync.scheduleUpload()
    }

    override fun onCreate() {
        super.onCreate()
        Defaults.init(this)
        DeviceIdentifier.init(this)
        DeleteEverything.init(this)
        LanguageManager.init(this)
        MicrophonePermission.appContext = this
        SampleCache.appContext = this
        RoundedTypeface.assets = assets
        UserProfile.init(this)
        // Before the profile backup first reads the instrument and the delay.
        net.youcansing.learn2sing.model.Instrument.removeUploadedInstruments(filesDir)
        net.youcansing.learn2sing.model.AutoMicDelay.holdStoredSettingInRange()
        ExerciseStore.init(this)
        VisualTemplateStore.init(this)
        AudioRouteManager.init(this)
        BookLessonLibrary.init(this)
        BookLessonProgress.init()
        RecommendationQueue.init()
        BlockedUsers.init()
        AccountBlock.init()
        ProfilePictureStore.init(this)
        SkillLevelStore.init()
        CommunitySync.init()

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                net.youcansing.learn2sing.screens.AppUsageTime.resume()
                net.youcansing.learn2sing.progress.PracticeSession.appDidBecomeActive()
                ProfileSync.appDidBecomeActive()
                RecommendationQueue.becameActive()
                net.youcansing.learn2sing.screens.CancellationFeedback.resendUnsent()
            }

            override fun onStop(owner: LifecycleOwner) {
                RecommendationQueue.leftForeground()
                net.youcansing.learn2sing.screens.AppUsageTime.pause()
                // The score screen's sound goes with the app.
                net.youcansing.learn2sing.audio.ScoreSoundPlayer.stop()
                // Filed before the backup is sent: the app may never come back to the
                // front to do it. Edits on an exercise's settings screen wait to be
                // announced until they settle; they go now too.
                net.youcansing.learn2sing.store.ExerciseStore.publishStagedEdits()
                net.youcansing.learn2sing.progress.PracticeSession.appDidEnterBackground()
                ProfileSync.appDidEnterBackground()
                Defaults.flush()
            }
        })

        AppScope.launch {
            DeleteEverything.finishPendingWipe()
            ProfileSync.start()
            SkillLevelStore.start()
            CommunitySync.start()
        }
    }
}
