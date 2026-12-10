package net.youcansing.learn2sing.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.visuals.AppAccent
import net.youcansing.learn2sing.visuals.AppTheme
import net.youcansing.learn2sing.visuals.SystemAppearance

/** The iOS system colours the screens are built from, for the appearance in use. */
@Immutable
data class Palette(
    val isDark: Boolean,
    /** systemBackground: behind plain (not grouped) screens. */
    val background: Color,
    val groupedBackground: Color,
    val cell: Color,
    val cellPressed: Color,
    val elevated: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val fill: Color,
    val tertiaryFill: Color,
    val accent: Color,
    val destructive: Color,
    val blue: Color,
    val green: Color,
    val orange: Color,
    val yellow: Color,
    val material: Color,
) {
    companion object {
        val light = Palette(
            isDark = false,
            background = Color.White,
            groupedBackground = Color(0xFFF2F2F7),
            cell = Color.White,
            cellPressed = Color(0xFFD1D1D6),
            elevated = Color.White,
            label = Color.Black,
            secondaryLabel = Color(0x993C3C43),
            tertiaryLabel = Color(0x4D3C3C43),
            separator = Color(0x4A3C3C43),
            fill = Color(0x33787880),
            tertiaryFill = Color(0x1F767680),
            accent = AppAccent,
            destructive = Color(0xFFFF3B30),
            blue = Color(0xFF007AFF),
            green = Color(0xFF34C759),
            orange = Color(0xFFFF9500),
            yellow = Color(0xFFFFCC00),
            material = Color(0xF2F9F9F9),
        )
        val dark = Palette(
            isDark = true,
            background = Color.Black,
            groupedBackground = Color.Black,
            cell = Color(0xFF1C1C1E),
            cellPressed = Color(0xFF3A3A3C),
            elevated = Color(0xFF2C2C2E),
            label = Color.White,
            secondaryLabel = Color(0x99EBEBF5),
            tertiaryLabel = Color(0x4DEBEBF5),
            separator = Color(0x99545458),
            fill = Color(0x5C787880),
            tertiaryFill = Color(0x3D767680),
            accent = AppAccent,
            destructive = Color(0xFFFF453A),
            blue = Color(0xFF0A84FF),
            green = Color(0xFF30D158),
            orange = Color(0xFFFF9F0A),
            yellow = Color(0xFFFFD60A),
            material = Color(0xF21C1C1E),
        )
    }
}

val LocalPalette = staticCompositionLocalOf { Palette.light }

/** Shortcut for the palette in use. */
val palette: Palette
    @Composable get() = LocalPalette.current

/** The text sizes of iOS's Dynamic Type at its default size. */
object TextStyles {
    val largeTitle = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 41.sp)
    val title = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
    val title2 = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
    val title3 = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp)
    val headline = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
    val body = TextStyle(fontSize = 17.sp, lineHeight = 22.sp)
    val callout = TextStyle(fontSize = 16.sp, lineHeight = 21.sp)
    val subheadline = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)
    val footnote = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
    val caption2 = TextStyle(fontSize = 11.sp, lineHeight = 13.sp)
}

/** Whether the app is dark right now: the theme setting, or the device's own. */
@Composable
fun appIsDark(): Boolean {
    val themeRaw = stringPref(AppTheme.storageKey, AppTheme.System.raw).value
    val system = isSystemInDarkTheme()
    LaunchedEffect(system) { SystemAppearance.isDark = system }
    return AppTheme.from(themeRaw).forcesDark ?: system
}

@Composable
fun L2STheme(content: @Composable () -> Unit) {
    val dark = appIsDark()
    val p = if (dark) Palette.dark else Palette.light
    val scheme = if (dark) {
        darkColorScheme(
            primary = AppAccent, onPrimary = Color.White, secondary = AppAccent,
            background = p.groupedBackground, surface = p.cell, onSurface = p.label,
            onBackground = p.label, surfaceVariant = p.elevated, onSurfaceVariant = p.secondaryLabel,
            surfaceContainer = p.elevated, surfaceContainerHigh = p.elevated, surfaceContainerHighest = p.elevated,
            surfaceContainerLow = p.cell, outline = p.separator, outlineVariant = p.separator, error = p.destructive,
        )
    } else {
        lightColorScheme(
            primary = AppAccent, onPrimary = Color.White, secondary = AppAccent,
            background = p.groupedBackground, surface = p.cell, onSurface = p.label,
            onBackground = p.label, surfaceVariant = p.groupedBackground, onSurfaceVariant = p.secondaryLabel,
            surfaceContainer = p.cell, surfaceContainerHigh = p.cell, surfaceContainerHighest = p.cell,
            surfaceContainerLow = p.cell, outline = p.separator, outlineVariant = p.separator, error = p.destructive,
        )
    }
    val base = Typography()
    val typography = base.copy(
        bodyLarge = base.bodyLarge.merge(TextStyles.body),
        bodyMedium = base.bodyMedium.merge(TextStyles.subheadline),
        titleLarge = base.titleLarge.merge(TextStyles.headline),
    )
    CompositionLocalProvider(
        LocalPalette provides p,
        LocalLayoutDirection provides LanguageManager.language.layoutDirection,
    ) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
