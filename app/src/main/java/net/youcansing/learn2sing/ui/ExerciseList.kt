package net.youcansing.learn2sing.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.store.ExerciseCategoryName
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.visuals.exercisePreviewColor
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.visuals.MenuVisualDefaults
import net.youcansing.learn2sing.visuals.MenuVisualKeys
import net.youcansing.learn2sing.visuals.colorFromHex
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a list row shows: an exercise, or one of the Home tab's cards. */
sealed class ExerciseRowContent {
    data object Exercise : ExerciseRowContent()
    data object Loading : ExerciseRowContent()
    data class Retry(val help: String) : ExerciseRowContent()
    /** Anything else the screen draws itself (a card), identified by `kind`. */
    data class Card(val kind: String, val selectable: Boolean = true) : ExerciseRowContent()

    val isSelectable: Boolean
        get() = when (this) {
            is Loading -> false
            is Card -> selectable
            else -> true
        }
}

data class ExerciseListRow(
    val exercise: Exercise,
    val pattern: List<MIDINote>,
    val content: ExerciseRowContent = ExerciseRowContent.Exercise,
    val uploaderName: String? = null,
    val isSelected: Boolean? = null,
    val isFavourite: Boolean = false,
    val swipeActionTitle: String = L("Settings"),
    val swipeActionIcon: ImageVector = Icons.Filled.Tune,
    val showsDelete: Boolean = false,
    val showsSettings: Boolean = true,
) {
    val id: UUID get() = exercise.id
}

data class ExerciseListSection(
    val category: String,
    val isCollapsed: Boolean,
    val totalCount: Int,
    val items: List<ExerciseListRow>,
    val showsCount: Boolean = true,
    val showsAdd: Boolean = false,
    val addHelp: String? = null,
    val showsChevron: Boolean = true,
    val nameIcon: ImageVector? = null,
    val displayName: String? = null,
    val allowsReorder: Boolean = true,
)

private sealed class FlatItem(val key: String, val section: Int) {
    class Header(section: Int, category: String) : FlatItem("h:$category", section)
    class Item(section: Int, category: String, val row: ExerciseListRow) : FlatItem("r:$category:${row.id}", section)
}

private class DragState(
    val key: String,
    val id: UUID,
    val grabOffset: Float,
    var pointerY: Float,
)

/**
 * The inset-grouped exercise list every tab is built on — the iOS app's
 * ExerciseCollectionList: collapsible category sections with a count, rows with the
 * pattern drawn at the end, a star for favourites, swipe right for an exercise's settings
 * and left to delete, press and hold to drag a row anywhere (into a collapsed category by
 * dropping on its header), pull to refresh, and paging as the end comes into view.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseList(
    sections: List<ExerciseListSection>,
    onSelect: (UUID, String) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    onSelectUploader: ((String) -> Unit)? = null,
    onRefresh: (suspend () -> Unit)? = null,
    onSettings: ((UUID) -> Unit)? = null,
    onDelete: ((UUID) -> Unit)? = null,
    onToggleCollapse: (String) -> Unit = {},
    onHeaderLongPress: () -> Unit = {},
    onAdd: ((String) -> Unit)? = null,
    onMove: ((UUID, String, UUID?) -> Unit)? = null,
    onDragChange: ((Boolean) -> Unit)? = null,
    movesStayInSection: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    loadMoreThreshold: Int = 30,
    showsLoadMoreSpinner: Boolean = false,
    highlightedID: UUID? = null,
    categoryHint: String? = null,
    onCategoryHintShown: (() -> Unit)? = null,
    onScroll: (() -> Unit)? = null,
    header: (LazyListScope.() -> Unit)? = null,
    footer: (LazyListScope.() -> Unit)? = null,
    cardContent: @Composable (ExerciseListRow) -> Unit = {},
) {
    val flat = remember(sections) {
        buildList {
            sections.forEachIndexed { index, section ->
                if (section.category.isNotEmpty()) add(FlatItem.Header(index, section.category))
                section.items.forEach { add(FlatItem.Item(index, section.category, it)) }
            }
        }
    }
    var drag by remember { mutableStateOf<DragState?>(null) }
    var working by remember { mutableStateOf<List<FlatItem>?>(null) }
    var pointerTick by remember { mutableFloatStateOf(0f) }
    val shown = working ?: flat
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val headerBounds = remember { mutableStateMapOf<String, IntRect>() }
    val currentSections by rememberUpdatedState(sections)
    val currentOnMove by rememberUpdatedState(onMove)
    var openSwipe by remember { mutableStateOf<String?>(null) }
    val highlight = remember { Animatable(0f) }
    var highlightKey by remember { mutableStateOf<String?>(null) }

    fun sectionOfIndex(list: List<FlatItem>, index: Int): Int {
        for (i in index downTo 0) {
            val item = list[i]
            if (item is FlatItem.Header) return item.section
        }
        return list.getOrNull(index)?.section ?: 0
    }

    fun canDropInto(sectionIndex: Int, from: Int): Boolean {
        val section = currentSections.getOrNull(sectionIndex) ?: return false
        if (!section.allowsReorder) return false
        return !movesStayInSection || sectionIndex == from
    }

    // The list items before the flat rows (a search field, say), whose count offsets
    // every index the layout reports.
    fun lazyIndexOffset(): Int {
        val first = state.layoutInfo.visibleItemsInfo.firstOrNull { (it.key as? String)?.startsWith("h:") == true || (it.key as? String)?.startsWith("r:") == true }
            ?: return 0
        val key = first.key as String
        val flatIndex = shown.indexOfFirst { it.key == key }
        return if (flatIndex < 0) 0 else first.index - flatIndex
    }

    fun updateDrag() {
        val d = drag ?: return
        val list = working ?: return
        val info = state.layoutInfo.visibleItemsInfo
        val draggedInfo = info.firstOrNull { it.key == d.key } ?: return
        val visualTop = d.pointerY - d.grabOffset
        val visualCenter = visualTop + draggedInfo.size / 2f
        val index = list.indexOfFirst { it.key == d.key }
        if (index < 0) return
        val fromSection = list[index].section
        // Downwards.
        val next = list.getOrNull(index + 1)
        if (next != null) {
            val nextInfo = info.firstOrNull { it.key == next.key }
            if (nextInfo != null && visualCenter > nextInfo.offset + nextInfo.size / 2f) {
                if (next !is FlatItem.Header || canDropInto(next.section, fromSection)) {
                    val moved = list.toMutableList()
                    val item = moved.removeAt(index)
                    moved.add(index + 1, item)
                    working = moved
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    return
                }
            }
        }
        // Upwards.
        val previous = list.getOrNull(index - 1)
        if (previous != null) {
            val previousInfo = info.firstOrNull { it.key == previous.key }
            if (previousInfo != null && visualCenter < previousInfo.offset + previousInfo.size / 2f) {
                val canMove = if (previous is FlatItem.Header) {
                    // Above a header is the end of the section before it.
                    index - 1 > 0 && canDropInto(sectionOfIndex(list, index - 2), fromSection)
                } else true
                if (canMove) {
                    val moved = list.toMutableList()
                    val item = moved.removeAt(index)
                    moved.add(index - 1, item)
                    working = moved
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
    }

    fun endDrag(commit: Boolean) {
        val d = drag ?: return
        val list = working
        drag = null
        working = null
        onDragChange?.invoke(false)
        if (!commit || list == null) return
        val index = list.indexOfFirst { it.key == d.key }
        if (index < 0) return
        val originalIndex = flat.indexOfFirst { it.key == d.key }
        val sectionIndex = sectionOfIndex(list, index)
        val category = currentSections.getOrNull(sectionIndex)?.category ?: return
        val next = list.getOrNull(index + 1) as? FlatItem.Item
        val beforeID = next?.takeIf { sectionOfIndex(list, index + 1) == sectionIndex }?.row?.id
        val originalSection = flat.getOrNull(originalIndex)?.section
        if (originalSection == sectionIndex && (originalIndex == index)) return
        currentOnMove?.invoke(d.id, category, beforeID)
    }

    // Auto-scroll while a row is held near an edge.
    LaunchedEffect(drag != null) {
        if (drag == null) return@LaunchedEffect
        while (isActive && drag != null) {
            val d = drag ?: break
            val viewport = state.layoutInfo.viewportEndOffset.toFloat()
            val start = state.layoutInfo.viewportStartOffset.toFloat()
            val edge = 120f
            val speed = when {
                d.pointerY < start + edge -> -(start + edge - d.pointerY) / 6f
                d.pointerY > viewport - edge -> (d.pointerY - (viewport - edge)) / 6f
                else -> 0f
            }
            if (speed != 0f) {
                state.scrollBy(speed)
                pointerTick += 1
                updateDrag()
            }
            delay(16)
        }
    }

    // Paging.
    if (onLoadMore != null) {
        val currentLoadMore by rememberUpdatedState(onLoadMore)
        LaunchedEffect(state, flat) {
            snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.key }
                .collect { key ->
                    val index = shown.indexOfFirst { it.key == key }
                    val rowsBelow = if (index < 0) shown.count { it is FlatItem.Item } else
                        shown.drop(index + 1).count { it is FlatItem.Item }
                    if (index >= 0 || key == "spinner") {
                        if (rowsBelow < loadMoreThreshold) currentLoadMore()
                    }
                }
        }
    }

    if (onScroll != null) {
        val currentOnScroll by rememberUpdatedState(onScroll)
        LaunchedEffect(state) {
            snapshotFlow { state.isScrollInProgress }.collect { if (it) currentOnScroll() }
        }
    }

    // Point out a row: scroll it into the middle and flash it.
    LaunchedEffect(highlightedID) {
        val id = highlightedID ?: return@LaunchedEffect
        delay(400)
        val index = flat.indexOfFirst { it is FlatItem.Item && it.row.id == id }
        if (index < 0) return@LaunchedEffect
        val key = flat[index].key
        val offset = lazyIndexOffset()
        state.animateScrollToItem(index + offset, -state.layoutInfo.viewportSize.height / 3)
        delay(400)
        highlightKey = key
        highlight.animateTo(1f, tween(250))
        delay(1200)
        highlight.animateTo(0f, tween(400))
        highlightKey = null
    }

    // The one-off hint pointing at a category header.
    LaunchedEffect(categoryHint, headerBounds.size) {
        val text = categoryHint ?: return@LaunchedEffect
        delay(400)
        if (state.isScrollInProgress) return@LaunchedEffect
        val firstHeader = state.layoutInfo.visibleItemsInfo.firstOrNull { (it.key as? String)?.startsWith("h:") == true }
            ?: return@LaunchedEffect
        val bounds = headerBounds[firstHeader.key as String] ?: return@LaunchedEffect
        HelpCenter.show(text, bounds)
        onCategoryHintShown?.invoke()
    }

    val listContent: @Composable () -> Unit = {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().background(palette.groupedBackground),
            contentPadding = PaddingValues(top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 24.dp),
        ) {
            header?.invoke(this)
            if (shown.firstOrNull() !is FlatItem.Header) item(key = "top-space") { Spacer(Modifier.heightIn(min = 18.dp)) }
            shown.forEachIndexed { index, item ->
                when (item) {
                    is FlatItem.Header -> item(key = item.key, contentType = "header") {
                        val section = sections.getOrNull(item.section) ?: return@item
                        SectionHeaderRow(
                            section = section,
                            onTap = { onToggleCollapse(section.category) },
                            onLongPress = onHeaderLongPress,
                            onAdd = if (section.showsAdd) ({ onAdd?.invoke(section.category) }) else null,
                            modifier = Modifier.onGloballyPositioned {
                                val p = it.positionInWindow()
                                headerBounds[item.key] = IntRect(IntOffset(p.x.toInt(), p.y.toInt()), it.size)
                            },
                        )
                    }
                    is FlatItem.Item -> item(key = item.key, contentType = item.row.content::class.simpleName) {
                        val prev = shown.getOrNull(index - 1)
                        val nextItem = shown.getOrNull(index + 1)
                        val isFirst = prev == null || prev is FlatItem.Header
                        val isLast = nextItem == null || nextItem is FlatItem.Header
                        val dragging = drag?.key == item.key
                        val sectionAllowsReorder = sections.getOrNull(item.section)?.allowsReorder ?: false
                        val density = LocalDensity.current
                        val rowModifier = Modifier
                            .zIndex(if (dragging) 1f else 0f)
                            .graphicsLayer {
                                val d = drag
                                if (d != null && d.key == item.key) {
                                    pointerTick
                                    val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == item.key }
                                    if (info != null) translationY = (d.pointerY - d.grabOffset) - info.offset
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    shadowElevation = with(density) { 12.dp.toPx() }
                                    shape = RoundedCornerShape(12.dp)
                                    clip = true
                                } else {
                                    translationY = 0f
                                }
                            }
                            .then(if (onMove != null && sectionAllowsReorder && item.row.content == ExerciseRowContent.Exercise) {
                                Modifier.pointerInput(item.key) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { offset ->
                                            val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == item.key }
                                                ?: return@detectDragGesturesAfterLongPress
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            openSwipe = null
                                            working = flat
                                            drag = DragState(item.key, item.row.id, offset.y, info.offset + offset.y)
                                            onDragChange?.invoke(true)
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            drag?.let { it.pointerY += amount.y }
                                            pointerTick += 1
                                            updateDrag()
                                        },
                                        onDragEnd = { endDrag(commit = true) },
                                        onDragCancel = { endDrag(commit = false) },
                                    )
                                }
                            } else Modifier)
                        val flash = if (highlightKey == item.key) palette.accent.copy(alpha = 0.3f * highlight.value) else Color.Transparent
                        FormCell(isFirst = isFirst || dragging, isLast = isLast || dragging,
                            separatorStart = if (item.row.isFavourite) 44.dp else 16.dp) {
                            Box(rowModifier) {
                                ExerciseRowView(
                                    row = item.row,
                                    flash = flash,
                                    openSwipe = openSwipe == item.key,
                                    onSwipeOpen = { open -> openSwipe = if (open) item.key else null },
                                    onClick = {
                                        if (openSwipe != null) { openSwipe = null; return@ExerciseRowView }
                                        if (item.row.content.isSelectable) onSelect(item.row.id, sections[item.section].category)
                                    },
                                    onSelectUploader = onSelectUploader,
                                    onSettings = if (onSettings != null && item.row.content == ExerciseRowContent.Exercise && item.row.showsSettings)
                                        ({ onSettings(item.row.id) }) else null,
                                    onDelete = if (onDelete != null && item.row.showsDelete) ({ onDelete(item.row.id) }) else null,
                                    cardContent = cardContent,
                                )
                            }
                        }
                    }
                }
            }
            if (showsLoadMoreSpinner) item(key = "spinner") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = palette.secondaryLabel)
                }
            }
            footer?.invoke(this)
        }
    }

    Box(modifier) {
        if (onRefresh != null) {
            var refreshing by remember { mutableStateOf(false) }
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    scope.launch {
                        onRefresh()
                        refreshing = false
                    }
                },
            ) { listContent() }
        } else {
            listContent()
        }
    }
}

@Composable
private fun SectionHeaderRow(
    section: ExerciseListSection,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onAdd: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(if (section.isCollapsed) 0f else 90f, tween(300), label = "chevron")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val name = section.displayName ?: ExerciseCategoryName.localized(section.category)
    Row(
        Modifier
            .fillMaxWidth()
            .pointerInput(section.category) {
                detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() })
            }
            .padding(start = formHorizontalInset + rowHorizontalPadding, end = formHorizontalInset + rowHorizontalPadding,
                top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            section.nameIcon?.let { Icon(it, null, tint = palette.accent, modifier = Modifier.size(16.dp)) }
            Text(name, style = TextStyles.subheadline, color = palette.secondaryLabel, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = modifier.weight(1f, fill = false))
            if (onAdd != null) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(palette.tertiaryFill)
                        .clickable(onClick = onAdd)
                        .explain(section.addHelp),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Add, L("Add"), tint = palette.accent, modifier = Modifier.size(16.dp)) }
            }
            if (section.showsCount && (section.isCollapsed || section.totalCount == 0)) {
                Text("(${section.totalCount})", style = TextStyles.subheadline, color = palette.tertiaryLabel)
            }
        }
        if (section.showsChevron) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = palette.tertiaryLabel,
                modifier = Modifier.size(20.dp).rotate(if (rtl) -rotation else rotation))
        }
    }
}

private val swipeActionWidth = 84.dp

@Composable
private fun ExerciseRowView(
    row: ExerciseListRow,
    flash: Color,
    openSwipe: Boolean,
    onSwipeOpen: (Boolean) -> Unit,
    onClick: () -> Unit,
    onSelectUploader: ((String) -> Unit)?,
    onSettings: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    cardContent: @Composable (ExerciseListRow) -> Unit,
) {
    val density = LocalDensity.current
    val actionPx = with(density) { swipeActionWidth.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var width by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(openSwipe) { if (!openSwipe && offset.value != 0f) offset.animateTo(0f) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Box(Modifier.fillMaxWidth().onGloballyPositioned { width = it.size.width.toFloat() }) {
        // The actions under the row.
        if (offset.value != 0f) {
            val leading = offset.value > 0 == !rtl
            Row(Modifier.matchParentSize()) {
                if (offset.value > 0) {
                    SwipeActionButton(
                        if (leading) row.swipeActionTitle else L("Delete"),
                        if (leading) row.swipeActionIcon else Icons.Filled.Delete,
                        if (leading) palette.blue else palette.destructive,
                        Modifier.width(with(density) { offset.value.toDp() }).fillMaxHeight(),
                    ) {
                        scope.launch { offset.animateTo(0f) }
                        onSwipeOpen(false)
                        if (leading) onSettings?.invoke() else onDelete?.invoke()
                    }
                    Spacer(Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                    SwipeActionButton(
                        if (leading) row.swipeActionTitle else L("Delete"),
                        if (leading) row.swipeActionIcon else Icons.Filled.Delete,
                        if (leading) palette.blue else palette.destructive,
                        Modifier.width(with(density) { (-offset.value).toDp() }).fillMaxHeight(),
                    ) {
                        scope.launch { offset.animateTo(0f) }
                        onSwipeOpen(false)
                        if (leading) onSettings?.invoke() else onDelete?.invoke()
                    }
                }
            }
        }
        val canLead = onSettings != null
        val canTrail = onDelete != null
        Row(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .fillMaxWidth()
                .background(palette.cell)
                .background(if (pressed && row.content.isSelectable) palette.cellPressed else flash)
                .then(if (canLead || canTrail) Modifier.pointerInput(canLead, canTrail, rtl) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val value = offset.value
                            val leadingSide = value > 0 == !rtl
                            scope.launch {
                                when {
                                    abs(value) > width * 0.55f -> {
                                        offset.animateTo(0f)
                                        onSwipeOpen(false)
                                        if (leadingSide) onSettings?.invoke() else onDelete?.invoke()
                                    }
                                    abs(value) > actionPx * 0.6f -> {
                                        offset.animateTo(if (value > 0) actionPx else -actionPx)
                                        onSwipeOpen(true)
                                    }
                                    else -> {
                                        offset.animateTo(0f)
                                        onSwipeOpen(false)
                                    }
                                }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { change, amount ->
                        val next = offset.value + amount
                        // Positive offsets reveal the leading action (the trailing one in RTL).
                        val allowsPositive = if (!rtl) canLead else canTrail
                        val allowsNegative = if (!rtl) canTrail else canLead
                        val clamped = when {
                            next > 0 && !allowsPositive -> 0f
                            next < 0 && !allowsNegative -> 0f
                            else -> next.coerceIn(-width, width)
                        }
                        change.consume()
                        scope.launch { offset.snapTo(clamped) }
                    }
                } else Modifier)
                .clickable(interaction, null, onClick = onClick)
                .heightIn(min = 44.dp)
                .padding(horizontal = rowHorizontalPadding, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (val content = row.content) {
                is ExerciseRowContent.Exercise -> {
                    if (row.isFavourite) Icon(Icons.Filled.Star, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    row.isSelected?.let { selected ->
                        Icon(if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                            tint = if (selected) palette.blue else palette.tertiaryLabel, modifier = Modifier.size(22.dp))
                    }
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(row.exercise.localizedName, style = TextStyles.body, color = palette.label, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        val uploader = row.uploaderName
                        if (!uploader.isNullOrEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Text(uploader, style = TextStyles.subheadline, color = palette.secondaryLabel, maxLines = 1,
                                modifier = if (onSelectUploader != null) Modifier.clickable { onSelectUploader(uploader) } else Modifier)
                        }
                    }
                    if (row.pattern.isNotEmpty()) PatternThumbnail(row.pattern)
                }
                is ExerciseRowContent.Loading -> Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = palette.secondaryLabel)
                }
                is ExerciseRowContent.Retry -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    FeedRetryIcon(content.help)
                }
                is ExerciseRowContent.Card -> Box(Modifier.fillMaxWidth()) { cardContent(row) }
            }
        }
    }
}

@Composable
private fun SwipeActionButton(title: String, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.background(color).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(title, style = TextStyles.caption, color = Color.White, maxLines = 1)
    }
}

/** The small drawing of a pattern at the end of a row, in the Visuals ▸ Menus colour. */
@Composable
fun PatternThumbnail(notes: List<MIDINote>, modifier: Modifier = Modifier.size(width = 64.dp, height = 26.dp)) {
    val hex = stringPref(MenuVisualKeys.exercisePreviewColor, MenuVisualDefaults.exercisePreviewColor).value
    val color = remember(hex) { colorFromHex(hex) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.graphicsLayer { if (rtl) scaleX = -1f }) {
        val first = notes.firstOrNull() ?: return@Canvas
        var minBeat = first.beat
        var maxEnd = first.beat + first.length
        var minPitch = first.pitch
        var maxPitch = first.pitch
        for (note in notes) {
            minBeat = minOf(minBeat, note.beat)
            maxEnd = maxOf(maxEnd, note.beat + note.length)
            minPitch = minOf(minPitch, note.pitch)
            maxPitch = maxOf(maxPitch, note.pitch)
        }
        val beatSpan = maxOf(maxEnd - minBeat, 0.001)
        val pitchSpan = maxPitch - minPitch
        val noteH = (size.height / (pitchSpan + 1)).coerceIn(2.dp.toPx(), 4.dp.toPx())
        for (note in notes) {
            val x = ((note.beat - minBeat) / beatSpan * size.width).toFloat()
            val w = maxOf((note.length / beatSpan * size.width).toFloat() - 1.dp.toPx(), 2.dp.toPx())
            val y = if (pitchSpan == 0) (size.height - noteH) / 2
            else (maxPitch - note.pitch).toFloat() / pitchSpan * (size.height - noteH)
            drawRoundRect(color, Offset(x, y), Size(w, noteH), CornerRadius(1.dp.toPx()))
        }
    }
}

/** The reload arrow a feed shows when it couldn't reach the server. */
@Composable
fun FeedRetryIcon(help: String) {
    Icon(Icons.Filled.Refresh, L("Try Again"), tint = palette.accent,
        modifier = Modifier.size(26.dp).explain(help))
}
