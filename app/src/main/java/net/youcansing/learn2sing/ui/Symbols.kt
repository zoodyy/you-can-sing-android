package net.youcansing.learn2sing.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** The Material icon standing in for an SF Symbol name the shared models carry. */
fun symbol(name: String): ImageVector = when (name) {
    "shippingbox" -> Icons.Filled.Inventory2
    "person.3" -> Icons.Filled.Groups
    "person" -> Icons.Filled.Person
    "globe" -> Icons.Filled.Public
    "lock" -> Icons.Filled.Lock
    "star" -> Icons.Filled.Star
    "line.3.horizontal" -> Icons.Filled.Reorder
    "chart.bar" -> Icons.Filled.BarChart
    "chart.line.uptrend.xyaxis" -> Icons.AutoMirrored.Filled.TrendingUp
    "clock" -> Icons.Filled.Schedule
    "timer" -> Icons.Filled.Timer
    "arrow.triangle.2.circlepath" -> Icons.Filled.Sync
    "textformat.abc" -> Icons.Filled.SortByAlpha
    "flame" -> Icons.Filled.Whatshot
    "heart" -> Icons.Filled.FavoriteBorder
    "play.circle" -> Icons.Filled.PlayCircleOutline
    "arrow.down.circle" -> Icons.Filled.ArrowCircleDown
    else -> Icons.AutoMirrored.Filled.Sort
}

/** A small grey heading inside a dropdown menu, as a SwiftUI menu `Section`'s title. */
@Composable
fun MenuSectionLabel(text: String) {
    Text(text, style = TextStyles.footnote, color = palette.secondaryLabel,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
}

@Composable
fun MenuDivider() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = palette.separator)

/** A menu row with a tick when on — a `Toggle` or a `Picker` choice in a SwiftUI menu. */
@Composable
fun CheckMenuItem(title: String, checked: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(title) },
        leadingIcon = { if (checked) Icon(Icons.Filled.Check, null, tint = palette.accent) else androidx.compose.foundation.layout.Spacer(Modifier.padding(12.dp)) },
        trailingIcon = icon?.let { { Icon(it, null) } },
        onClick = onClick,
    )
}
