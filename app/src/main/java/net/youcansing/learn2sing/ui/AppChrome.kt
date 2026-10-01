package net.youcansing.learn2sing.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** What a screen asks of the app around it: playback hiding the tab bar. */
object AppChrome {
    private var tabBarHiders by mutableIntStateOf(0)
    val isTabBarHidden: Boolean get() = tabBarHiders > 0

    fun hideTabBar() { tabBarHiders += 1 }
    fun showTabBar() { tabBarHiders = maxOf(0, tabBarHiders - 1) }
}
