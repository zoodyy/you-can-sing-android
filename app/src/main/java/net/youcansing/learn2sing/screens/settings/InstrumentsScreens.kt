package net.youcansing.learn2sing.screens.settings

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.audio.InstrumentPreviewPlayer
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Instrument
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.palette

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

/** The "Instruments" screen inside the Audio settings: the sounds the app can play the
 *  notes with. Tapping a name picks it; the speaker beside it plays a short sample. */
@Composable
fun InstrumentsScreen() {
    var instrumentRaw by stringPref(Instrument.storageKey, Instrument.Piano.raw)
    // Leaving the screen cuts a sample short and hands the audio back, so nothing is
    // left playing behind it.
    DisposableEffect(Unit) { onDispose { InstrumentPreviewPlayer.stop() } }
    SettingsForm(SettingsScreenID.Instruments) {
        section {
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
    }
}
