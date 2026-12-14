package net.youcansing.learn2sing.screens

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.screens.community.CommunityDestination
import net.youcansing.learn2sing.screens.community.CommunityTab
import net.youcansing.learn2sing.screens.exercises.ExercisesDestination
import net.youcansing.learn2sing.screens.exercises.ExercisesTab
import net.youcansing.learn2sing.screens.home.HomeDestination
import net.youcansing.learn2sing.screens.home.HomeTab
import net.youcansing.learn2sing.screens.intro.IntroTutorial
import net.youcansing.learn2sing.screens.intro.IntroTutorialScreen
import net.youcansing.learn2sing.screens.settings.SettingsDestination
import net.youcansing.learn2sing.screens.settings.SettingsScreenID
import net.youcansing.learn2sing.screens.settings.SettingsTab
import net.youcansing.learn2sing.ui.AlertCenter
import net.youcansing.learn2sing.ui.AppChrome
import net.youcansing.learn2sing.ui.HelpBubbleHost
import net.youcansing.learn2sing.ui.L2STheme
import net.youcansing.learn2sing.ui.MessageDialog
import net.youcansing.learn2sing.ui.NavHost
import net.youcansing.learn2sing.ui.NavStack
import net.youcansing.learn2sing.ui.ToastOverlay
import net.youcansing.learn2sing.ui.appIsDark
import net.youcansing.learn2sing.ui.palette

enum class AppTab { Home, Exercises, Community, Settings }

/** Which tab is showing, and the way other screens open a Settings screen. */
object AppNavigation {
    var selectedTab by mutableStateOf(AppTab.Home)
    var pendingSettingsScreen by mutableStateOf<SettingsScreenID?>(null)

    fun openSettings(screen: SettingsScreenID) {
        pendingSettingsScreen = screen
        selectedTab = AppTab.Settings
    }

    fun stack(tab: AppTab): NavStack = when (tab) {
        AppTab.Home -> HomeTab.nav
        AppTab.Exercises -> ExercisesTab.nav
        AppTab.Community -> CommunityTab.nav
        AppTab.Settings -> SettingsTab.nav
    }
}

/** The four tabs, each with its own navigation stack — the iOS app's ContentView. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppShell() {
    L2STheme {
        val dark = appIsDark()
        val view = LocalView.current
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        val holder = rememberSaveableStateHolder()
        androidx.compose.runtime.LaunchedEffect(Unit) { IntroTutorial.presentIfNeeded() }
        val imeVisible = WindowInsets.isImeVisible
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = palette.groupedBackground,
                bottomBar = {
                    if (!AppChrome.isTabBarHidden && !imeVisible) TabBar()
                },
            ) { padding ->
                // The tab bar already covers the system navigation bar, so screens asking for that
                // inset get nothing while it shows, and the full inset once it hides (playback).
                val tabBar = PaddingValues(bottom = padding.calculateBottomPadding())
                Box(Modifier.fillMaxSize().padding(tabBar).consumeWindowInsets(tabBar)) {
                    val tab = AppNavigation.selectedTab
                    holder.SaveableStateProvider(tab.name) {
                        when (tab) {
                            AppTab.Home -> NavHost(HomeTab.nav) { HomeDestination(it) }
                            AppTab.Exercises -> NavHost(ExercisesTab.nav) { ExercisesDestination(it) }
                            AppTab.Community -> NavHost(CommunityTab.nav) { CommunityDestination(it) }
                            AppTab.Settings -> NavHost(SettingsTab.nav) { SettingsDestination(it) }
                        }
                    }
                }
            }
            // Over every screen, as the confetti a record bursts into flies past the tab bar.
            net.youcansing.learn2sing.ui.ConfettiOverlay()
            ToastOverlay()
            HelpBubbleHost()
            AlertCenter.current?.let { alert ->
                MessageDialog(alert.title, alert.message, onDismiss = { AlertCenter.dismiss() })
            }
            CancellationFeedbackOverlay()
            OrientationNoticeOverlay()
            if (IntroTutorial.isPresented) IntroTutorialScreen()
        }
        // The first turn from portrait into landscape asks whether it was meant (phones
        // only: a tablet or an unfolded foldable is there to be turned).
        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val isPhone = configuration.smallestScreenWidthDp < 600
        val currentConfiguration = androidx.compose.runtime.rememberUpdatedState(configuration)
        androidx.compose.runtime.LaunchedEffect(isLandscape) {
            OrientationNotice.orientationChanged(isLandscape, isPhone) {
                currentConfiguration.value.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            }
        }
        // The rating pop-up, once a run has earned it and the exercise has been left.
        val askCount = ReviewPrompt.askCount
        androidx.compose.runtime.LaunchedEffect(askCount) {
            if (askCount > 0) (view.context as? Activity)?.let { ReviewSheet.request(it) }
        }
    }
}

/**
 * The store's own rating sheet, which the rating pop-up puts up: Google Play's in-app
 * review, as iOS asks StoreKit. Like StoreKit, Play decides for itself whether the sheet
 * actually shows (it holds back for an install that didn't come from Play, or one it has
 * asked recently), so this only asks, and goes quietly when the answer is no.
 */
object ReviewSheet {
    fun request(activity: Activity) {
        val manager = com.google.android.play.core.review.ReviewManagerFactory.create(activity)
        manager.requestReviewFlow().addOnCompleteListener { request ->
            if (!request.isSuccessful || activity.isFinishing || activity.isDestroyed) return@addOnCompleteListener
            manager.launchReviewFlow(activity, request.result)
        }
    }
}

@Composable
private fun TabBar() {
    NavigationBar(containerColor = palette.material) {
        tabItem(AppTab.Home, L("Home"), Icons.Filled.Home, Icons.Outlined.Home)
        tabItem(AppTab.Exercises, L("Exercises"), Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)
        tabItem(AppTab.Community, L("Community"), Icons.Filled.Groups, Icons.Outlined.Groups)
        tabItem(AppTab.Settings, L("Settings"), Icons.Filled.Settings, Icons.Outlined.Settings)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.tabItem(tab: AppTab, title: String, selected: ImageVector, unselected: ImageVector) {
    val isSelected = AppNavigation.selectedTab == tab
    NavigationBarItem(
        selected = isSelected,
        onClick = {
            if (isSelected) AppNavigation.stack(tab).popToRoot() else AppNavigation.selectedTab = tab
        },
        icon = { Icon(if (isSelected) selected else unselected, null) },
        label = { Text(title) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = palette.accent,
            selectedTextColor = palette.accent,
            indicatorColor = palette.accent.copy(alpha = 0.15f),
            unselectedIconColor = palette.secondaryLabel,
            unselectedTextColor = palette.secondaryLabel,
        ),
    )
}
