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
import net.youcansing.learn2sing.settings.DeleteEverything
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.visuals.VisualTemplateStore

/** Brings the stores up in the order the iOS app's launch does, then starts the syncs. */
class L2SApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        var t = System.nanoTime()
        fun mark(name: String) { val now = System.nanoTime(); android.util.Log.i("L2SStartup", "$name ${(now - t) / 1_000_000} ms"); t = now }
        Defaults.init(this)
        mark("Defaults")
        DeviceIdentifier.init(this)
        mark("DeviceIdentifier")
        LanguageManager.init(this)
        mark("LanguageManager")
        MicrophonePermission.appContext = this
        SampleCache.appContext = this
        UserProfile.init(this)
        mark("UserProfile")
        ExerciseStore.init(this)
        mark("ExerciseStore")
        VisualTemplateStore.init(this)
        mark("VisualTemplateStore")
        CustomInstrumentStore.init(this)
        mark("CustomInstrumentStore")
        AudioRouteManager.init(this)
        mark("AudioRouteManager")
        BookLessonLibrary.init(this)
        mark("BookLessonLibrary")
        BookLessonProgress.init()
        mark("BookLessonProgress")
        RecommendationQueue.init()
        mark("RecommendationQueue")
        BlockedUsers.init()
        mark("BlockedUsers")
        AccountBlock.init()
        mark("AccountBlock")
        ProfilePictureStore.init(this)
        mark("ProfilePictureStore")
        SkillLevelStore.init()
        mark("SkillLevelStore")
        CommunitySync.init()
        mark("CommunitySync")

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
