package net.youcansing.learn2sing

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.audio.CustomInstrumentStore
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
    override fun onCreate() {
        super.onCreate()
        Defaults.init(this)
        DeviceIdentifier.init(this)
        LanguageManager.init(this)
        MicrophonePermission.appContext = this
        SampleCache.appContext = this
        RoundedTypeface.assets = assets
        UserProfile.init(this)
        ExerciseStore.init(this)
        VisualTemplateStore.init(this)
        CustomInstrumentStore.init(this)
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
                ProfileSync.appDidBecomeActive()
                RecommendationQueue.becameActive()
            }

            override fun onStop(owner: LifecycleOwner) {
                RecommendationQueue.leftForeground()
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
