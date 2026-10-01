package net.youcansing.learn2sing.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.visuals.colorFromHex
import net.youcansing.learn2sing.visuals.hexString
import net.youcansing.learn2sing.visuals.hexStringWithAlpha

/** A colour setting's row: its title and a swatch that opens the picker — SwiftUI's
 *  `ColorPicker`. The value is the hex string the iOS app stores. */
@Composable
fun ColorPickerRow(title: String, hex: String, onChange: (String) -> Unit, supportsOpacity: Boolean = false, help: String? = null) {
    var open by remember { mutableStateOf(false) }
    val color = colorFromHex(hex)
    FormRow(onClick = { open = true }, help = help) {
        Text(title, style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
        Swatch(color, 28)
    }
    if (open) {
        ColorPickerDialog(title, color, supportsOpacity, onDismiss = { open = false }) {
            onChange(if (supportsOpacity) it.hexStringWithAlpha() else it.hexString())
        }
    }
}

@Composable
private fun Swatch(color: Color, side: Int) {
    Box(
        Modifier
            .size(side.dp)
            .clip(CircleShape)
            .background(checkerboard())
            .background(color)
            .border(1.dp, palette.separator, CircleShape)
    )
}

private fun checkerboard(): Brush = Brush.linearGradient(listOf(Color.LightGray, Color.White, Color.LightGray))

private val presets = listOf(
    "#FF3B30", "#FF9500", "#FFCC00", "#34C759", "#00C7BE", "#30B0C7", "#007AFF", "#5856D6",
    "#AF52DE", "#CD49FD", "#FF2D55", "#A2845E", "#FFFFFF", "#8E8E93", "#3A3A3C", "#000000",
)

@Composable
fun ColorPickerDialog(title: String, initial: Color, supportsOpacity: Boolean, onDismiss: () -> Unit, onPick: (Color) -> Unit) {
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(android.graphics.Color.argb(255,
            (initial.red * 255).toInt(), (initial.green * 255).toInt(), (initial.blue * 255).toInt()), it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    var alpha by remember { mutableFloatStateOf(if (supportsOpacity) initial.alpha else 1f) }
    val current = Color.hsv(hue, saturation, value, alpha)
    var hexText by remember { mutableStateOf(if (supportsOpacity) initial.hexStringWithAlpha() else initial.hexString()) }
    fun set(color: Color) {
        val out = FloatArray(3)
        android.graphics.Color.colorToHSV(android.graphics.Color.argb(255, (color.red * 255).toInt(),
            (color.green * 255).toInt(), (color.blue * 255).toInt()), out)
        hue = out[0]; saturation = out[1]; value = out[2]
        if (supportsOpacity) alpha = color.alpha
    }
    fun syncHex() {
        val c = Color.hsv(hue, saturation, value, alpha)
        hexText = if (supportsOpacity) c.hexStringWithAlpha() else c.hexString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        containerColor = palette.elevated,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Saturation (x) and brightness (y) for the picked hue.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.6f)
                        .clip(RoundedCornerShape(10.dp))
                        .pointerInput(Unit) {
                            fun pick(p: Offset) {
                                saturation = (p.x / size.width).coerceIn(0f, 1f)
                                value = 1f - (p.y / size.height).coerceIn(0f, 1f)
                                syncHex()
                            }
                            detectTapGestures { pick(it) }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                saturation = (change.position.x / size.width).coerceIn(0f, 1f)
                                value = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                                syncHex()
                            }
                        }
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        val p = Offset(saturation * size.width, (1 - value) * size.height)
                        drawCircle(Color.White, 9.dp.toPx(), p, style = Stroke(3.dp.toPx()))
                        drawCircle(Color.Black.copy(alpha = 0.4f), 10.5f.dp.toPx(), p, style = Stroke(1.dp.toPx()))
                    }
                }
                GradientSlider(hue / 360f, Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) })) {
                    hue = it * 360f
                    syncHex()
                }
                if (supportsOpacity) {
                    GradientSlider(alpha, Brush.horizontalGradient(listOf(current.copy(alpha = 0f), current.copy(alpha = 1f)))) {
                        alpha = it
                        syncHex()
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    presets.take(8).forEach { hex ->
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(colorFromHex(hex))
                            .border(1.dp, palette.separator, CircleShape)
                            .clickable { set(colorFromHex(hex).copy(alpha = alpha)); syncHex() })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    presets.drop(8).forEach { hex ->
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(colorFromHex(hex))
                            .border(1.dp, palette.separator, CircleShape)
                            .clickable { set(colorFromHex(hex).copy(alpha = alpha)); syncHex() })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(current).border(1.dp, palette.separator, RoundedCornerShape(8.dp)))
                    OutlinedTextField(hexText, { text ->
                        hexText = text
                        val cleaned = text.trim().removePrefix("#")
                        if (cleaned.length == 6 || (supportsOpacity && cleaned.length == 8)) {
                            runCatching { set(colorFromHex("#$cleaned")) }
                        }
                    }, singleLine = true, label = { Text(L("Hex")) }, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(Color.hsv(hue, saturation, value, alpha))
                onDismiss()
            }) { Text(L("Done"), color = palette.accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel"), color = palette.accent) } },
    )
}

@Composable
private fun GradientSlider(fraction: Float, brush: Brush, onChange: (Float) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(brush)
            .pointerInput(Unit) {
                detectTapGestures { onChange((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ -> onChange((change.position.x / size.width).coerceIn(0f, 1f)) }
            }
    ) {
        Canvas(Modifier.matchParentSize()) {
            val x = fraction * size.width
            drawCircle(Color.White, size.height / 2 - 2.dp.toPx(), Offset(x.coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2))
            drawCircle(Color.Black.copy(alpha = 0.25f), size.height / 2 - 2.dp.toPx(),
                Offset(x.coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2), style = Stroke(1.dp.toPx()))
        }
    }
}

@Suppress("unused")
private val unusedSize = Size.Zero
