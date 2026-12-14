package net.youcansing.learn2sing.ui

import net.youcansing.learn2sing.i18n.LanguageManager
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Builds an inset-grouped list — the iOS `Form` / `List(.insetGrouped)` look. */
class FormScope(val lazy: LazyListScope, private val keyIndex: MutableMap<Any, Int>? = null) {
    private var sectionCount = 0
    private var itemCount = 0

    fun section(
        header: String? = null,
        footer: String? = null,
        headerHelp: String? = null,
        key: Any? = null,
        headerContent: (@Composable () -> Unit)? = null,
        footerContent: (@Composable () -> Unit)? = null,
        content: SectionScope.() -> Unit,
    ) {
        val sectionKey = key ?: "section-${sectionCount}"
        sectionCount += 1
        val scope = SectionScope().apply(content)
        key?.let { keyIndex?.put(it, itemCount) }
        itemCount += 1
        lazy.item(key = "$sectionKey-header", contentType = "header") {
            val flash = flashAlpha(key)
            Box(Modifier.background(palette.accent.copy(alpha = 0.3f * flash))) {
                when {
                    headerContent != null -> headerContent()
                    header != null -> SectionHeader(header, help = headerHelp)
                    else -> Spacer(Modifier.height(18.dp))
                }
            }
        }
        val rows = scope.rows
        rows.forEachIndexed { index, (rowKey, row) ->
            rowKey?.let { keyIndex?.put(it, itemCount) }
            itemCount += 1
            lazy.item(key = rowKey?.let { "$sectionKey-$it" } ?: "$sectionKey-row-$index", contentType = "row") {
                val flash = flashAlpha(rowKey)
                FormCell(isFirst = index == 0, isLast = index == rows.lastIndex,
                    background = palette.accent.copy(alpha = 0.3f * flash).compositeOver(palette.cell)) { row() }
            }
        }
        itemCount += 1
        lazy.item(key = "$sectionKey-footer", contentType = "footer") {
            when {
                footerContent != null -> footerContent()
                footer != null -> SectionFooter(footer)
                else -> Spacer(Modifier.height(4.dp))
            }
        }
    }

    /** Something outside any section's card. */
    fun item(key: Any? = null, content: @Composable () -> Unit) {
        itemCount += 1
        lazy.item(key = key) { content() }
    }
}

class SectionScope {
    val rows = mutableListOf<Pair<Any?, @Composable () -> Unit>>()

    fun row(key: Any? = null, content: @Composable () -> Unit) {
        rows += key to content
    }
}

val formHorizontalInset = 16.dp
private val sliderKnob = 28.dp
val rowHorizontalPadding = 16.dp

/** The row a settings search result points at, washed in the accent colour for a moment. */
object FormFlash {
    var flashing by mutableStateOf<Any?>(null)
}

@Composable
private fun flashAlpha(key: Any?): Float {
    val target = if (key != null && FormFlash.flashing == key) 1f else 0f
    val value by androidx.compose.animation.core.animateFloatAsState(target,
        androidx.compose.animation.core.tween(if (target > 0) 250 else 400), label = "flash")
    return value
}

@Composable
fun Form(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    keyIndex: MutableMap<Any, Int>? = null,
    content: FormScope.() -> Unit,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().background(palette.groupedBackground),
        state = state,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
    ) {
        FormScope(this, keyIndex).content()
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, help: String? = null,
                  besideText: (@Composable RowScope.() -> Unit)? = null,
                  trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = formHorizontalInset + rowHorizontalPadding, end = formHorizontalInset + rowHorizontalPadding,
                top = 22.dp, bottom = 7.dp)
            .explain(help),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (besideText != null) {
            Text(text, style = TextStyles.footnote.copy(), color = palette.secondaryLabel)
            besideText()
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        } else {
            Text(text, style = TextStyles.footnote.copy(), color = palette.secondaryLabel, modifier = Modifier.weight(1f))
        }
        trailing?.invoke(this)
    }
}

@Composable
fun SectionFooter(text: String) {
    Text(
        text,
        style = TextStyles.footnote,
        color = palette.secondaryLabel,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = formHorizontalInset + rowHorizontalPadding, end = formHorizontalInset + rowHorizontalPadding,
                top = 7.dp, bottom = 4.dp),
    )
}

/** One row's card slice: rounded where the section starts and ends, a hairline between. */
@Composable
fun FormCell(isFirst: Boolean, isLast: Boolean, inset: Dp = formHorizontalInset, separatorStart: Dp = rowHorizontalPadding,
             background: Color = palette.cell, content: @Composable () -> Unit) {
    val radius = 12.dp
    val shape = RoundedCornerShape(
        topStart = if (isFirst) radius else 0.dp, topEnd = if (isFirst) radius else 0.dp,
        bottomStart = if (isLast) radius else 0.dp, bottomEnd = if (isLast) radius else 0.dp,
    )
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = inset)
            .clip(shape)
            .background(background)
    ) {
        content()
        if (!isLast) HorizontalDivider(Modifier.padding(start = separatorStart), thickness = 0.5.dp, color = palette.separator)
    }
}

/** The body of a row: 44 dp tall at least, padded, optionally tappable, with help. */
@Composable
fun FormRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    help: String? = null,
    enabled: Boolean = true,
    minHeight: Dp = 44.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .background(if (pressed && onClick != null) palette.cellPressed else Color.Transparent)
            .then(if (onClick != null) Modifier.clickable(interaction, null, enabled = enabled, onClick = onClick) else Modifier)
            .explain(help)
            .padding(horizontal = rowHorizontalPadding, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun RowIcon(icon: ImageVector, tint: Color = palette.accent) {
    Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
}

@Composable
fun Chevron() {
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = palette.tertiaryLabel, modifier = Modifier.size(22.dp))
}

/** A title with an optional value and a chevron when it opens something. */
@Composable
fun LabelRow(
    title: String,
    value: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    subtitle: String? = null,
    chevron: Boolean = onClickDefault,
    titleColor: Color? = null,
    help: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    FormRow(onClick = onClick, help = help, enabled = enabled) {
        icon?.let { RowIcon(it, iconTint ?: palette.accent) }
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyles.body, color = if (!enabled) palette.tertiaryLabel else titleColor ?: palette.label)
            subtitle?.let { Text(it, style = TextStyles.footnote, color = palette.secondaryLabel) }
        }
        value?.let {
            Text(it, style = TextStyles.body, color = palette.secondaryLabel, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
        }
        if (chevron && onClick != null) Chevron()
    }
}

private const val onClickDefault = true

@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    help: String? = null,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    FormRow(help = help, onClick = if (enabled) ({ onCheckedChange(!checked) }) else null) {
        icon?.let { RowIcon(it) }
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyles.body, color = if (enabled) palette.label else palette.tertiaryLabel)
            subtitle?.let { Text(it, style = TextStyles.footnote, color = palette.secondaryLabel) }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = palette.green,
                checkedThumbColor = Color.White,
                checkedBorderColor = palette.green,
                uncheckedTrackColor = palette.fill,
                uncheckedThumbColor = Color.White,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** A row whose value is picked from a menu, as SwiftUI's menu-style `Picker`. */
@Composable
fun <T> PickerRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    help: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    FormRow(help = help, onClick = { open = true }, enabled = enabled) {
        icon?.let { RowIcon(it) }
        Text(title, style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label(selected), style = TextStyles.body, color = palette.secondaryLabel, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                Icon(Icons.Filled.UnfoldMore, null, tint = palette.secondaryLabel, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(label(option)) },
                        trailingIcon = if (option == selected) ({ Icon(Icons.Filled.Check, null) }) else null,
                        onClick = {
                            open = false
                            onSelect(option)
                        },
                    )
                }
            }
        }
    }
}

/** One option of a selection list, ticked when chosen. */
@Composable
fun CheckRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    help: String? = null,
    subtitle: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    FormRow(onClick = onClick, help = help) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyles.body, color = palette.label)
            subtitle?.let { Text(it, style = TextStyles.footnote, color = palette.secondaryLabel) }
        }
        if (selected) Icon(Icons.Filled.Check, null, tint = palette.accent, modifier = Modifier.size(20.dp))
        trailing?.invoke(this)
    }
}

/** A tappable action: accent text, red when destructive. */
@Composable
fun ButtonRow(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    centered: Boolean = false,
    enabled: Boolean = true,
    help: String? = null,
) {
    val color = when {
        !enabled -> palette.tertiaryLabel
        destructive -> palette.destructive
        else -> palette.accent
    }
    FormRow(onClick = onClick, help = help, enabled = enabled) {
        if (centered) Spacer(Modifier.weight(1f))
        icon?.let { Icon(it, null, tint = color, modifier = Modifier.size(20.dp)) }
        Text(title, style = TextStyles.body, color = color, textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            modifier = if (centered) Modifier else Modifier.weight(1f))
        if (centered) Spacer(Modifier.weight(1f))
    }
}

/** A value with − / + buttons, as SwiftUI's `Stepper`. */
@Composable
fun StepperRow(
    title: String,
    value: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
    help: String? = null,
    subtitle: String? = null,
) {
    FormRow(help = help) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyles.body, color = palette.label)
            subtitle?.let { Text(it, style = TextStyles.footnote, color = palette.secondaryLabel) }
        }
        Text(value, style = TextStyles.body, color = palette.secondaryLabel)
        Stepper(onDecrement, onIncrement, canDecrement, canIncrement)
    }
}

@Composable
fun Stepper(onDecrement: () -> Unit, onIncrement: () -> Unit, canDecrement: Boolean = true, canIncrement: Boolean = true) {
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(palette.tertiaryFill),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RepeatingButton(onDecrement, canDecrement) {
            Text("−", style = TextStyles.title3, color = if (canDecrement) palette.label else palette.tertiaryLabel)
        }
        Box(Modifier.width(0.5.dp).height(18.dp).background(palette.separator))
        RepeatingButton(onIncrement, canIncrement) {
            Text("+", style = TextStyles.title3, color = if (canIncrement) palette.label else palette.tertiaryLabel)
        }
    }
}

/** A button that repeats while held, as a stepper's do. */
@Composable
fun RepeatingButton(onClick: () -> Unit, enabled: Boolean, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val currentClick by androidx.compose.runtime.rememberUpdatedState(onClick)
    androidx.compose.runtime.LaunchedEffect(pressed, enabled) {
        if (!pressed || !enabled) return@LaunchedEffect
        kotlinx.coroutines.delay(500)
        while (true) {
            currentClick()
            kotlinx.coroutines.delay(90)
        }
    }
    Box(
        Modifier
            .size(width = 46.dp, height = 32.dp)
            .clickable(interaction, null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SliderRow(
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    title: String? = null,
    valueText: String? = null,
    steps: Int = 0,
    help: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .explain(help)
            .padding(horizontal = rowHorizontalPadding, vertical = 8.dp)
    ) {
        if (title != null || valueText != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title ?: "", style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                valueText?.let { Text(it, style = TextStyles.body, color = palette.secondaryLabel) }
            }
        }
        val active = palette.accent
        val inactive = palette.fill
        // iOS's slider: a white knob with a shadow, on a thin track filled up to the knob's centre.
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            thumb = {
                Box(Modifier.size(sliderKnob).shadow(3.dp, CircleShape).background(Color.White, CircleShape))
            },
            track = { state ->
                val span = state.valueRange.endInclusive - state.valueRange.start
                val fraction = if (span > 0) ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f) else 0f
                // The track is laid out between the knob's two end positions; it is drawn out
                // under the knob at both ends, so it spans the row as iOS's does.
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    val overhang = sliderKnob.toPx() / 2
                    val radius = CornerRadius(size.height / 2)
                    drawRoundRect(inactive, topLeft = Offset(-overhang, 0f),
                        size = Size(size.width + 2 * overhang, size.height), cornerRadius = radius)
                    drawRoundRect(active, topLeft = Offset(-overhang, 0f),
                        size = Size(overhang + fraction * size.width, size.height), cornerRadius = radius)
                }
            },
        )
    }
}

/**
 * A slider for a setting kept as a share, with its value as a percentage at the end of the
 * title while a finger is on the slider: always laid out and only faded, so the title never
 * shifts when it appears. The explanation is on the title only, since holding the slider
 * still is how a value is read without changing it. Values snap to a thousandth.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PercentSliderRow(
    title: String,
    value: Double,
    onValueChange: (Double) -> Unit,
    range: ClosedFloatingPointRange<Double>,
    help: String? = null,
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val dragged by interaction.collectIsDraggedAsState()
    val touched = pressed || dragged
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (touched) 1f else 0f,
        androidx.compose.animation.core.tween(200), label = "percent")
    val locale = LanguageManager.language.locale
    val format = remember(locale) {
        java.text.NumberFormat.getPercentInstance(locale).apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }
    }
    val percent = format.format(value)
    Column(Modifier.fillMaxWidth().padding(horizontal = rowHorizontalPadding, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().explain(help), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
            Text(percent, style = TextStyles.body.copy(fontFeatureSettings = "tnum"), color = palette.secondaryLabel,
                modifier = Modifier.graphicsLayer { this.alpha = alpha }.clearAndSetSemantics { })
        }
        val active = palette.accent
        val inactive = palette.fill
        Slider(
            value = value.toFloat(),
            onValueChange = { raw ->
                val snapped = Math.round(raw * 1000.0) / 1000.0
                if (snapped != value) onValueChange(snapped)
            },
            valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
            interactionSource = interaction,
            modifier = Modifier.semantics { stateDescription = percent },
            thumb = {
                Box(Modifier.size(sliderKnob).shadow(3.dp, CircleShape).background(Color.White, CircleShape))
            },
            track = { state ->
                val span = state.valueRange.endInclusive - state.valueRange.start
                val fraction = if (span > 0) ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f) else 0f
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    val overhang = sliderKnob.toPx() / 2
                    val radius = CornerRadius(size.height / 2)
                    drawRoundRect(inactive, topLeft = Offset(-overhang, 0f),
                        size = Size(size.width + 2 * overhang, size.height), cornerRadius = radius)
                    drawRoundRect(active, topLeft = Offset(-overhang, 0f),
                        size = Size(overhang + fraction * size.width, size.height), cornerRadius = radius)
                }
            },
        )
    }
}

/** A plain text field filling its row, as in a SwiftUI `Form`. */
@Composable
fun TextFieldRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    help: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    textStyle: TextStyle = TextStyles.body,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .explain(help)
            .padding(horizontal = rowHorizontalPadding, vertical = 11.dp),
        // A multi-line field starts its text, and its placeholder, at the top.
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
    ) {
        if (value.isEmpty()) Text(placeholder, style = textStyle, color = palette.tertiaryLabel)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            enabled = enabled,
            textStyle = textStyle.copy(color = palette.label),
            cursorBrush = SolidColor(palette.accent),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Content padding for a list under a top bar and above the tab bar. */
fun PaddingValues.plus(extraBottom: Dp) = PaddingValues(
    top = calculateTopPadding(), bottom = calculateBottomPadding() + extraBottom)
