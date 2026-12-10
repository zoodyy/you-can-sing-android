package net.youcansing.learn2sing.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.audio.CustomInstrument
import net.youcansing.learn2sing.audio.CustomInstrumentStore
import net.youcansing.learn2sing.audio.InstrumentPreviewPlayer
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Instrument
import net.youcansing.learn2sing.model.describePitch
import net.youcansing.learn2sing.model.parsePitchInput
import net.youcansing.learn2sing.model.pitchInputText
import net.youcansing.learn2sing.ui.ButtonRow
import net.youcansing.learn2sing.ui.Chevron
import net.youcansing.learn2sing.ui.ConfirmDialog
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.LabelRow
import net.youcansing.learn2sing.ui.LocalNav
import net.youcansing.learn2sing.ui.MessageDialog
import net.youcansing.learn2sing.ui.TextFieldRow
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import java.util.UUID

/** The speaker button beside an instrument, pulsing while its sample plays. */
@Composable
private fun SampleButton(isPlaying: Boolean, onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "sample")
    val pulse by transition.animateFloat(0.4f, 1f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "pulse")
    Box(Modifier.size(44.dp, 32.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Filled.VolumeUp, L("Play Sample"), tint = palette.accent,
            modifier = Modifier.size(22.dp).alpha(if (isPlaying) pulse else 1f))
    }
}

@Composable
fun InstrumentsScreen() {
    val context = LocalContext.current
    var instrumentRaw by stringPref(Instrument.storageKey, Instrument.Piano.raw)
    var alert by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { CustomInstrumentStore.importFile(context, uri) }
            .onSuccess { SettingsTab.nav.push(SettingsRoute.CustomInstrument(it.id)) }
            .onFailure { alert = L("That file could not be imported: %s", it.localizedMessage ?: "") }
    }
    DisposableEffect(Unit) { onDispose { InstrumentPreviewPlayer.stop() } }
    SettingsForm(
        SettingsScreenID.Instruments,
        actions = {
            IconButton(onClick = { picker.launch(arrayOf("audio/mpeg", "audio/wav", "audio/x-wav", "audio/wave")) },
                modifier = Modifier.explain(L("Uploads an MP3 or WAV file holding one single sound, to play the notes with."))) {
                Icon(Icons.Filled.Add, L("Add"))
            }
        },
    ) {
        section(L("Built-in"), key = "section.instruments.builtIn") {
            Instrument.entries.forEach { instrument ->
                row(SettingsCatalog.instrumentKey(instrument)) {
                    FormRow(onClick = { instrumentRaw = instrument.raw }, help = SettingsCatalog.help(SettingsCatalog.instrumentKey(instrument))) {
                        Text(instrument.title, style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                        if (instrumentRaw == instrument.raw) Icon(Icons.Filled.Check, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                        SampleButton(InstrumentPreviewPlayer.isPlaying(instrument)) { InstrumentPreviewPlayer.play(instrument) }
                    }
                }
            }
        }
        section(L("Custom"), key = "section.instruments.custom", headerHelp = SettingsCatalog.help("section.instruments.custom")) {
            CustomInstrumentStore.instruments.forEach { instrument ->
                row(instrument.id) {
                    net.youcansing.learn2sing.ui.SwipeActionRow(onAction = { CustomInstrumentStore.delete(instrument.id) }) {
                        FormRow(onClick = { SettingsTab.nav.push(SettingsRoute.CustomInstrument(instrument.id)) },
                            help = L("A sound you uploaded yourself. Tap the name to open it, the speaker to hear it, and swipe left to delete it.")) {
                            Column(Modifier.weight(1f)) {
                                Text(instrument.name, style = TextStyles.body, color = palette.label)
                                Text(describePitch(instrument.baseFrequency), style = TextStyles.footnote, color = palette.secondaryLabel)
                            }
                            if (instrumentRaw == CustomInstrumentStore.selectionTag(instrument.id)) {
                                Icon(Icons.Filled.Check, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                            }
                            SampleButton(InstrumentPreviewPlayer.isPlaying(instrument)) { InstrumentPreviewPlayer.play(instrument) }
                            Chevron()
                        }
                    }
                }
            }
        }
    }
    alert?.let { MessageDialog(L("Instruments"), it, onDismiss = { alert = null }) }
}

@Composable
fun CustomInstrumentDetailScreen(id: UUID) {
    val nav = LocalNav.current
    val instrument = CustomInstrumentStore.instrument(id) ?: return
    var instrumentRaw by stringPref(Instrument.storageKey, Instrument.Piano.raw)
    var name by remember { mutableStateOf(instrument.name) }
    var pitchText by remember { mutableStateOf(pitchInputText(instrument.baseFrequency)) }
    var confirmingDelete by remember { mutableStateOf(false) }
    val isSelected = instrumentRaw == CustomInstrumentStore.selectionTag(id)
    fun update(transform: (CustomInstrument) -> CustomInstrument) {
        CustomInstrumentStore.instrument(id)?.let { CustomInstrumentStore.update(transform(it)) }
    }
    net.youcansing.learn2sing.ui.Screen(title = instrument.name) { padding ->
        net.youcansing.learn2sing.ui.Form(contentPadding = androidx.compose.foundation.layout.PaddingValues(top = padding.calculateTopPadding())) {
            section(L("Name")) {
                row {
                    TextFieldRow(name, {
                        name = it
                        update { i -> i.copy(name = it) }
                    }, L("Name"), help = L("What this sound is called in the list of instruments."))
                }
            }
            section(L("Pitch of the Recording")) {
                row {
                    TextFieldRow(pitchText, { text ->
                        pitchText = text
                        parsePitchInput(text)?.let { hz -> update { it.copy(baseFrequency = hz) } }
                    }, L("e.g. C3 or 130.81"),
                        help = L("The note (e.g. C3) or frequency in Hz (e.g. 130.81) of the recorded sound. Playback shifts the recording up or down from here to reach each note."))
                }
                row {
                    val hz = parsePitchInput(pitchText)
                    LabelRow(L("Interpreted as"), value = hz?.let { describePitch(it) } ?: L("Not recognized"),
                        help = L("The note (e.g. C3) or frequency in Hz (e.g. 130.81) of the recorded sound. Playback shifts the recording up or down from here to reach each note."))
                }
            }
            section {
                row {
                    FormRow(onClick = if (isSelected) null else ({ instrumentRaw = CustomInstrumentStore.selectionTag(id) }),
                        help = L("Makes this the sound the notes are played with everywhere in the app.")) {
                        Text(L("Use for Playback"), style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                        if (isSelected) Icon(Icons.Filled.Check, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
            section {
                row {
                    ButtonRow(L("Delete Instrument"), { confirmingDelete = true }, icon = Icons.Filled.Delete, destructive = true,
                        centered = true, help = L("Deletes this sound and the file it came from. This cannot be undone."))
                }
            }
        }
    }
    if (confirmingDelete) {
        ConfirmDialog(L("Delete Instrument?"), L("“%s” and its audio file will be deleted. This cannot be undone.", instrument.name),
            L("Delete"), destructive = true, onDismiss = { confirmingDelete = false }, onConfirm = {
                nav.pop()
                CustomInstrumentStore.delete(id)
            })
    }
}
