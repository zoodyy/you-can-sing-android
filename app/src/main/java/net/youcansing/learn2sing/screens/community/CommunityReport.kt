package net.youcansing.learn2sing.screens.community

import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.model.TextLimit
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.FeedbackSender
import net.youcansing.learn2sing.community.PublicIdentifier
import net.youcansing.learn2sing.core.lower
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.profile.BlockedUser
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.ui.Form
import net.youcansing.learn2sing.ui.MessageDialog
import net.youcansing.learn2sing.ui.SheetScreen
import net.youcansing.learn2sing.ui.TextFieldRow
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.ToggleRow
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import java.util.UUID

/** What a report is about: a public exercise, or a public profile. */
sealed class CommunityReport {
    data class Exercise(val id: UUID, val name: String, val uploaderID: String?, val uploaderName: String) : CommunityReport()
    data class Profile(val id: String, val name: String) : CommunityReport()

    private val subject: String get() = if (this is Exercise) "Public Exercise" else "Public Profile"

    private val reference: String
        get() = when (this) {
            is Exercise -> "Reported exercise: $name\nExercise id: ${id.lower}\n" +
                "Uploaded by: ${uploaderName.ifEmpty { "unknown" }}\nUploader id: ${uploaderID ?: "unknown"}"
            is Profile -> "Reported profile: $name\nUser id: $id"
        }

    val isOwn: Boolean
        get() = when (this) {
            is Exercise -> uploaderID == PublicIdentifier.user
            is Profile -> id == PublicIdentifier.user
        }

    val blockTarget: BlockedUser?
        get() = when (this) {
            is Exercise -> uploaderID?.let { BlockedUser(it, uploaderName) }
            is Profile -> BlockedUser(id, name)
        }

    val buttonHelp: String
        get() = when (this) {
            is Exercise -> L("Tells the developer about this exercise if it's offensive, spam or doesn't belong here. You can also block whoever made it, which hides everything they publish from you.")
            is Profile -> L("Tells the developer about this profile if its name, picture or description is offensive or doesn't belong here. You can also block this user, which hides everything they publish from you.")
        }

    val sheetTitle: String get() = if (this is Exercise) L("Report Exercise") else L("Report Profile")
    val prompt: String get() = if (this is Exercise) L("Why are you reporting this exercise?") else L("Why are you reporting this profile?")

    suspend fun send(message: String, blocking: Boolean): Boolean {
        val reason = message.ifEmpty { "(No reason given.)" }
        val block = if (blocking) "\nThe reporter blocked this user." else ""
        return FeedbackSender.send("Report", subject, "$reason\n\n---\n$reference$block", "")
    }
}

/** The report sheet: a reason, an optional block, Send. */
@Composable
fun CommunityReportSheet(report: CommunityReport, onDismiss: () -> Unit) {
    var message by remember { mutableStateOf("") }
    var blocksUser by remember { mutableStateOf(false) }
    var isSending by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val trimmed = message.trim()
    val canSend = !isSending && (trimmed.isNotEmpty() || (blocksUser && report.blockTarget != null))
    SheetScreen(
        title = report.sheetTitle,
        onDismissRequest = onDismiss,
        dismissible = !isSending && trimmed.isEmpty(),
        leading = {
            TextButton(onClick = onDismiss, modifier = Modifier.explain(L("Closes this without sending a report."))) {
                Text(L("Cancel"), color = palette.accent)
            }
        },
        trailing = {
            TextButton(
                enabled = canSend,
                modifier = Modifier.explain(L("Sends your report to the developer, along with what it's about, and blocks the user if you turned that on. It stays grayed out until you've written a reason or turned on blocking.")),
                onClick = {
                    isSending = true
                    val target = if (blocksUser) report.blockTarget else null
                    scope.launch {
                        val sent = report.send(trimmed, target != null)
                        isSending = false
                        if (!sent) {
                            failure = L("Your report couldn't be sent. Check your connection and try again.")
                            return@launch
                        }
                        if (target != null) {
                            BlockedUsers.block(target)
                            ToastCenter.show(L("Reported and Blocked!"))
                        } else {
                            ToastCenter.show(L("Report Sent!"))
                        }
                        onDismiss()
                    }
                },
            ) {
                if (isSending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(L("Send"), fontWeight = FontWeight.SemiBold, color = if (canSend) palette.accent else palette.tertiaryLabel)
            }
        },
    ) {
        Form {
            section {
                row {
                    TextFieldRow(message, { message = it.limited(TextLimit.reportMessage) }, report.prompt, singleLine = false, minLines = 5,
                        help = L("Why you're reporting it. The more exactly you say what's wrong, the easier it is to do something about it."))
                }
            }
            report.blockTarget?.let { target ->
                section {
                    row {
                        ToggleRow(
                            if (target.name.isEmpty()) L("Block this user") else L("Block %s", target.name),
                            blocksUser, { blocksUser = it },
                            help = L("Hides this user's exercises and profile from you everywhere in the app. You can unblock them in Settings under Profile."),
                        )
                    }
                }
            }
        }
    }
    failure?.let { MessageDialog(L("Report Not Sent"), it, onDismiss = { failure = null }) }
}
