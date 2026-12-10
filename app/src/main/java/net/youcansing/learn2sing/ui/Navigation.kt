package net.youcansing.learn2sing.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import net.youcansing.learn2sing.i18n.L

/** Anything that can be pushed onto a tab's stack. Each feature declares its own. */
interface Route

/** A pushed route with an identity of its own, so the same route can be on a stack twice
 *  and each keeps its own saved state. */
class NavEntry(val id: Long, val route: Route)

/**
 * One tab's navigation stack — SwiftUI's `NavigationStack(path:)`: a list of routes the
 * screens push onto and pop off; the top one is shown.
 */
class NavStack(root: Route) {
    private var nextID = 1L
    val entries = mutableStateListOf(NavEntry(0, root))
    /** Whether the last change went deeper (for the slide direction). */
    var lastWasPush by mutableStateOf(true)
        private set

    /** Told of every change, old routes then new — what the iOS screens'
     *  `.onChange(of: navigationPath)` handlers hear. */
    val listeners = mutableListOf<(List<Route>, List<Route>) -> Unit>()

    private inline fun changing(block: () -> Unit) {
        val old = routes
        block()
        val new = routes
        if (old != new) listeners.toList().forEach { it(old, new) }
    }

    val top: NavEntry get() = entries.last()
    val routes: List<Route> get() = entries.map { it.route }
    val canPop: Boolean get() = entries.size > 1

    fun push(route: Route) = changing {
        lastWasPush = true
        entries.add(NavEntry(nextID++, route))
    }

    fun pop(count: Int = 1) = changing {
        val n = minOf(count, entries.size - 1)
        if (n > 0) {
            lastWasPush = false
            repeat(n) { entries.removeAt(entries.size - 1) }
        }
    }

    fun popToRoot() = pop(entries.size - 1)

    /** Pops back to (but keeping) the newest entry matching `predicate`. */
    fun popTo(predicate: (Route) -> Boolean) {
        val index = entries.indexOfLast { predicate(it.route) }
        if (index < 0) return
        pop(entries.size - 1 - index)
    }

    /** Replaces the top with `route`, as advancing through a queue does. */
    fun replaceTop(route: Route, popping: Int = 0) = changing {
        lastWasPush = true
        repeat(minOf(popping, entries.size - 1)) { entries.removeAt(entries.size - 1) }
        if (entries.size > 1) entries.removeAt(entries.size - 1)
        entries.add(NavEntry(nextID++, route))
    }

    /** Drops every entry `predicate` rejects (the root always stays). */
    fun removeAll(predicate: (Route) -> Boolean) = changing {
        val kept = entries.filterIndexed { index, entry -> index == 0 || !predicate(entry.route) }
        if (kept.size != entries.size) {
            lastWasPush = false
            entries.clear()
            entries.addAll(kept)
        }
    }

    /** Pops everything from the first entry `predicate` matches upwards. */
    fun cutFrom(predicate: (Route) -> Boolean) {
        val index = entries.indexOfFirst { predicate(it.route) }
        if (index <= 0) return
        pop(entries.size - index)
    }
}

val LocalNav = staticCompositionLocalOf<NavStack> { error("no navigation stack") }

/** Shows the stack's top screen, sliding between them, with the system back gesture
 *  popping. Screens further down keep their scroll positions and text. */
@Composable
fun NavHost(stack: NavStack, modifier: Modifier = Modifier, content: @Composable (Route) -> Unit) {
    val holder = rememberSaveableStateHolder()
    BackHandler(enabled = stack.canPop) { stack.pop() }
    CompositionLocalProvider(LocalNav provides stack) {
        AnimatedContent(
            targetState = stack.top,
            modifier = modifier,
            transitionSpec = {
                if (stack.lastWasPush) {
                    (slideInHorizontally(tween(300)) { it } + fadeIn(tween(300))) togetherWith
                        (slideOutHorizontally(tween(300)) { -it / 4 } + fadeOut(tween(300)))
                } else {
                    (slideInHorizontally(tween(300)) { -it / 4 } + fadeIn(tween(300))) togetherWith
                        (slideOutHorizontally(tween(300)) { it } + fadeOut(tween(300)))
                }
            },
            contentKey = { it.id },
            label = "nav",
        ) { entry ->
            holder.SaveableStateProvider(entry.id) {
                content(entry.route)
            }
        }
    }
    // Forget the saved state of entries that have been popped.
    val ids = stack.entries.map { it.id }.toSet()
    androidx.compose.runtime.LaunchedEffect(ids) {
        val maxID = ids.maxOrNull() ?: 0
        for (id in 0..maxID) if (id !in ids) holder.removeState(id)
    }
}

/**
 * A screen with its navigation bar: a large title on the tabs' first screens, an inline
 * one with a back arrow on the ones pushed above them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(
    title: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    titleContent: (@Composable () -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    background: Color = palette.groupedBackground,
    showsBar: Boolean = true,
    onBack: (() -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val nav = LocalNav.current
    val back = onBack ?: if (nav.canPop) ({ nav.pop() }) else null
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = background,
        // Opaque: iOS blurs what scrolls under its bar, and a see-through bar without the
        // blur would show the list's text through it, sharp and faint.
        scrolledContainerColor = palette.material.copy(alpha = 1f),
        titleContentColor = palette.label,
        actionIconContentColor = palette.accent,
        navigationIconContentColor = palette.accent,
    )
    val navIcon: @Composable () -> Unit = navigationIcon ?: {
        if (back != null) {
            IconButton(onClick = back, modifier = Modifier.explain(null)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back"))
            }
        }
    }
    if (onBack != null) BackHandler(onBack = onBack)
    if (large) {
        val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Scaffold(
            modifier = modifier.nestedScroll(scroll.nestedScrollConnection),
            containerColor = background,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                if (showsBar) LargeTopAppBar(
                    title = titleContent ?: { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = navIcon, actions = actions, colors = colors, scrollBehavior = scroll,
                )
            },
        ) { padding -> Box(Modifier.fillMaxSize().background(background).imePadding()) { content(padding) } }
    } else {
        val scroll = TopAppBarDefaults.pinnedScrollBehavior()
        Scaffold(
            modifier = modifier.nestedScroll(scroll.nestedScrollConnection),
            containerColor = background,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                if (showsBar) TopAppBar(
                    title = titleContent ?: {
                        Text(title, style = TextStyles.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = navIcon, actions = actions, colors = colors, scrollBehavior = scroll,
                )
            },
        ) { padding -> Box(Modifier.fillMaxSize().background(background).imePadding()) { content(padding) } }
    }
}
