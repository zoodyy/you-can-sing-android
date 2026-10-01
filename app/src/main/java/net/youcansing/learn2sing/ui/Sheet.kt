package net.youcansing.learn2sing.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * A screen presented over the current one — SwiftUI's `.sheet` with its own navigation
 * bar: a cancel action at the start, a confirming one at the end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetScreen(
    title: String,
    onDismissRequest: () -> Unit,
    dismissible: Boolean = true,
    leading: @Composable () -> Unit = {},
    trailing: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = false,
        ),
    ) {
        L2STheme {
            Box(Modifier.fillMaxSize().systemBarsPadding().padding(top = 12.dp)) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(palette.groupedBackground)
                        .imePadding()
                ) {
                    CenterAlignedTopAppBar(
                        title = { Text(title, style = TextStyles.headline) },
                        navigationIcon = leading,
                        actions = { trailing() },
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = palette.groupedBackground,
                            titleContentColor = palette.label,
                            navigationIconContentColor = palette.accent,
                            actionIconContentColor = palette.accent,
                        ),
                        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                    )
                    Box(Modifier.weight(1f)) { content() }
                }
            }
        }
    }
}
