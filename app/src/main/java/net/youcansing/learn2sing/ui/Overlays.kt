package net.youcansing.learn2sing.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.i18n.L

/** The brief confirmations ("Exercise Saved!") shown in the middle of the screen. */
object ToastCenter {
    var message by mutableStateOf<String?>(null)
        private set
    var icon by mutableStateOf(Icons.Filled.CheckCircle)
        private set
    private var hide: Job? = null
    private var suppressNext = false

    fun show(message: String, icon: ImageVector = Icons.Filled.CheckCircle) {
        if (suppressNext) {
            suppressNext = false
            return
        }
        hide?.cancel()
        this.icon = icon
        this.message = message
        hide = AppScope.launch {
            delay(1500)
            this@ToastCenter.message = null
        }
    }

    fun suppressNext() {
        suppressNext = true
    }
}

@Composable
fun ToastOverlay() {
    val message = ToastCenter.message
    var shown by remember { mutableStateOf("") }
    if (message != null) shown = message
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
        ) {
            Row(
                Modifier
                    .shadow(8.dp, CircleShape)
                    .background(palette.material, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(ToastCenter.icon, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text(shown, style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.label)
            }
        }
    }
}

/** An alert with a confirming action (red when destructive) and Cancel. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    cancelLabel: String = L("Cancel"),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = message?.let { { Text(it) } },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmLabel, color = if (destructive) palette.destructive else palette.accent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(cancelLabel, color = palette.accent) } },
        containerColor = palette.elevated,
    )
}

/** An alert with only an OK button. */
@Composable
fun MessageDialog(title: String, message: String?, onDismiss: () -> Unit, okLabel: String = L("OK")) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = message?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(okLabel, color = palette.accent) } },
        containerColor = palette.elevated,
    )
}

/** An alert with several buttons stacked, as a SwiftUI alert with more than two. */
@Composable
fun ChoiceDialog(title: String, message: String?, choices: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit,
                 destructiveIndex: Int? = null, cancelLabel: String? = L("Cancel")) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = message?.let { { Text(it) } },
        confirmButton = {
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.End) {
                choices.forEachIndexed { index, (label, action) ->
                    TextButton(onClick = { onDismiss(); action() }) {
                        Text(label, color = if (index == destructiveIndex) palette.destructive else palette.accent)
                    }
                }
                cancelLabel?.let { TextButton(onClick = onDismiss) { Text(it, color = palette.accent) } }
            }
        },
        containerColor = palette.elevated,
    )
}

/** An alert asking for a line of text (a name). */
@Composable
fun TextInputDialog(
    title: String,
    message: String? = null,
    initial: String = "",
    placeholder: String = "",
    confirmLabel: String = L("OK"),
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    allowsEmpty: Boolean = false,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            androidx.compose.foundation.layout.Column {
                message?.let { Text(it, modifier = Modifier.padding(bottom = 12.dp)) }
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    placeholder = { Text(placeholder) },
                    keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                    modifier = Modifier.focusRequester(focus),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()); onDismiss() },
                enabled = allowsEmpty || text.isNotBlank(),
            ) { Text(confirmLabel, color = if (allowsEmpty || text.isNotBlank()) palette.accent else palette.tertiaryLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel"), color = palette.accent) } },
        containerColor = palette.elevated,
    )
}
