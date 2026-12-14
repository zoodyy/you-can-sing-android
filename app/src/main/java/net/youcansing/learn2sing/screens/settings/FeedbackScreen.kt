package net.youcansing.learn2sing.screens.settings

import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.model.TextLimit
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.FeedbackSender
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.LocalNav
import net.youcansing.learn2sing.ui.MessageDialog
import net.youcansing.learn2sing.ui.PickerRow
import net.youcansing.learn2sing.ui.SectionFooter
import net.youcansing.learn2sing.ui.TextFieldRow
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.palette

private enum class FeedbackType(val raw: String) {
    Bug("Bug"), FeatureRequest("Feature Request"), Feedback("Feedback"), Question("Question");
    val title: String get() = if (this == FeatureRequest) L("Feature request") else L(raw)
}

private val feedbackLocations = listOf("Home", "Exercises", "Community", "Settings", "Other")

private fun looksLikeEmail(address: String): Boolean {
    val parts = address.split("@")
    if (parts.size != 2 || parts[0].isEmpty()) return false
    val domain = parts[1]
    val dot = domain.lastIndexOf('.')
    if (dot <= 0 || dot == domain.length - 1) return false
    return address.none { it.isWhitespace() }
}

@Composable
fun FeedbackScreen() {
    val nav = LocalNav.current
    var typeRaw by rememberSaveable { mutableStateOf("") }
    var locationRaw by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var isSending by rememberSaveable { mutableStateOf(false) }
    var failure by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val type = FeedbackType.entries.firstOrNull { it.raw == typeRaw }
    val trimmedMessage = message.trim()
    val trimmedEmail = email.trim()
    val emailRequired = type == FeedbackType.Question
    val emailMalformed = trimmedEmail.isNotEmpty() && !looksLikeEmail(trimmedEmail)
    val emailMissing = emailRequired && trimmedEmail.isEmpty()
    val canSend = type != null && trimmedMessage.isNotEmpty() && !emailMalformed && !emailMissing

    SettingsForm(SettingsScreenID.Feedback) {
        section {
            row("feedback.type") {
                PickerRow(L("Type") + " *", listOf("") + FeedbackType.entries.map { it.raw }, typeRaw,
                    { raw -> if (raw.isEmpty()) L("Not set") else FeedbackType.entries.first { it.raw == raw }.title },
                    { typeRaw = it }, help = SettingsCatalog.help("feedback.type"))
            }
            row("feedback.location") {
                PickerRow(L("Where in the app"), listOf("") + feedbackLocations, locationRaw,
                    { if (it.isEmpty()) L("Not set") else L(it) }, { locationRaw = it }, help = SettingsCatalog.help("feedback.location"))
            }
        }
        section(L("Message") + " *") {
            row("feedback.message") {
                TextFieldRow(message, { message = it.limited(TextLimit.feedbackMessage) }, L("What would you like to say?"), singleLine = false, minLines = 5,
                    help = SettingsCatalog.help("feedback.message"),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }
        }
        section(if (emailRequired) L("Email") + " *" else L("Email"), footerContent = {
            Column {
                SectionFooter(if (emailRequired) L("Required for a question, since there's no way to answer you without it.")
                else L("Optional, and only needed if you'd like an answer. Left blank, your message is still read."))
                if (emailMalformed) Text(L("That doesn't look like an email address."), style = TextStyles.footnote, color = palette.destructive,
                    modifier = Modifier.padding(horizontal = 32.dp))
            }
        }) {
            row("feedback.email") {
                TextFieldRow(email, { email = it.limited(TextLimit.email) }, L("name@example.com"), help = SettingsCatalog.help("feedback.email"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false))
            }
        }
        section(footerContent = {
            Column {
                SectionFooter(L("*Required fields"))
                val hint = when {
                    type == null -> L("Choose a type before sending.")
                    trimmedMessage.isEmpty() -> L("Write a message before sending.")
                    emailMissing -> L("Add your email address before sending.")
                    else -> null
                }
                hint?.let { SectionFooter(it) }
            }
        }) {
            row("feedback.send") {
                FormRow(onClick = if (canSend && !isSending) ({
                    isSending = true
                    scope.launch {
                        val sent = FeedbackSender.send(type.raw, locationRaw, trimmedMessage, trimmedEmail)
                        isSending = false
                        if (!sent) {
                            failure = L("Your message couldn't be sent. Check your connection and try again.")
                        } else {
                            ToastCenter.show(L("Message Sent!"))
                            nav.pop()
                        }
                    }
                }) else null, help = SettingsCatalog.help("feedback.send")) {
                    Spacer(Modifier.weight(1f))
                    if (isSending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text(L("Send"), style = TextStyles.body, color = if (canSend) palette.accent else palette.tertiaryLabel)
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    failure?.let { MessageDialog(L("Message Not Sent"), it, onDismiss = { failure = null }) }
}
