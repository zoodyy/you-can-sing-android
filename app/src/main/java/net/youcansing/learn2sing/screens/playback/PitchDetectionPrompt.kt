package net.youcansing.learn2sing.screens.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.PitchDetection
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.ui.L2STheme
import net.youcansing.learn2sing.ui.LocalNav
import net.youcansing.learn2sing.ui.NavStack
import net.youcansing.learn2sing.ui.PrimaryButton
import net.youcansing.learn2sing.ui.Route
import net.youcansing.learn2sing.ui.SegmentedControl
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import java.util.UUID

/** The one-off question, after a few scored runs, about how the pitch line should trade
 *  delay for steadiness. */
object PitchDetectionPrompt {
    const val scoredRunsBeforeAsking = 4
    private const val shownKey = "didShowPitchDetectionPrompt"

    val isDue: Boolean
        get() {
            if (Defaults.bool(shownKey) == true) return false
            var runs = 0
            for (history in ScoreHistory.all().values) {
                runs += history.size
                if (runs >= scoredRunsBeforeAsking) return true
            }
            return false
        }

    fun markShown() = Defaults.set(shownKey, true)
}

object PitchDetectionTrial {
    val exerciseID: UUID = UUID.fromString("AA855D4A-4571-4AA4-AE69-FECC0BFBE44D")
    val exercise: Exercise? get() = ExerciseStore.bundledOriginal(exerciseID)
    val help: String
        get() = L("Plays an exercise on repeat, so you can switch between the choices while you sing and see how each one draws your line.")
}

val pitchDetectionHeadingHelp: String
    get() = L("How quickly your pitch line follows your voice. The slower choices wait a moment to see what comes next, so consonants and mouth sounds throw the line off less, and your score allows for the wait.")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PitchDetectionPromptSheet(onDismiss: () -> Unit) {
    var detectionRaw by stringPref(PitchDetection.storageKey, PitchDetection.defaultValue.raw)
    val selection = PitchDetection.from(detectionRaw) ?: PitchDetection.defaultValue
    var isTrying by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = palette.groupedBackground) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(Modifier.fillMaxWidth().explain(pitchDetectionHeadingHelp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.AutoMirrored.Filled.ShowChart, null, tint = palette.accent, modifier = Modifier.size(40.dp))
                Text(L("Pitch Detection"), style = TextStyles.title2, color = palette.label)
                Text(L("How quickly your pitch line follows your voice. Slower choices are thrown off less by consonants, and your score allows for the wait."),
                    style = TextStyles.subheadline, color = palette.secondaryLabel, textAlign = TextAlign.Center)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.clip(RoundedCornerShape(14.dp)).background(palette.cell)) {
                    PitchDetection.entries.forEachIndexed { index, detection ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = palette.separator)
                        val isSelected = detection == selection
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { detectionRaw = detection.raw }
                                .explain(detection.help)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(detection.title, style = TextStyles.body, color = palette.label)
                                detection.recommendation?.let { (text, recommended) ->
                                    val color = if (recommended) palette.green else palette.orange
                                    Text(text, style = TextStyles.caption.copy(fontWeight = FontWeight.SemiBold), color = color,
                                        modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.15f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                            Icon(if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                                tint = if (isSelected) palette.accent else palette.tertiaryLabel)
                        }
                    }
                }
                Text(selection.help, style = TextStyles.footnote, color = palette.secondaryLabel,
                    modifier = Modifier.padding(horizontal = 4.dp).explain(L("What the checked choice above does to your pitch line.")))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accent.copy(alpha = 0.15f))
                    .clickable(enabled = PitchDetectionTrial.exercise != null) {
                        // Over this sheet rather than over the run.
                        net.youcansing.learn2sing.core.MicrophonePermission.askIfNeeded { isTrying = true }
                    }
                    .explain(PitchDetectionTrial.help)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayCircleOutline, null, tint = palette.accent)
                Text("  " + L("Try It Out"), style = TextStyles.headline, color = palette.accent)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(L("You can change this anytime in Settings under Voice."), style = TextStyles.footnote,
                    color = palette.secondaryLabel, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().explain(L("The Voice screen in Settings lists the same choices, with Try It Out beside them.")))
                PrimaryButton(L("Done"), onDismiss, Modifier.fillMaxWidth(), help = L("Keeps the checked choice and closes this."))
            }
        }
    }
    if (isTrying) {
        PitchDetectionTrialCover(onClose = { isTrying = false }) {
            isTrying = false
            onDismiss()
        }
    }
}

/** The bar under the trial's playback: the three choices, what the picked one does, and
 *  the button that keeps it. */
@Composable
fun PitchDetectionTrialPanel(selection: PitchDetection, onSelect: (PitchDetection) -> Unit, onChosen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(palette.material)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SegmentedControl(PitchDetection.entries, selection, { it.shortTitle }, onSelect,
            Modifier.explain(L("Switches how your pitch line is drawn straight away, so you can compare the choices while you sing.")))
        Text(selection.help, style = TextStyles.footnote, color = palette.secondaryLabel,
            modifier = Modifier.explain(L("What the selected choice does to your pitch line.")))
        PrimaryButton(L("Use This Pitch Detection"), {
            Defaults.set(PitchDetection.storageKey, selection.raw)
            onChosen()
        }, Modifier.fillMaxWidth(), help = L("Makes the selected choice your pitch detection and leaves this screen."))
    }
}

private object TrialRoot : Route

/** The pitch detection trial over everything else: the bundled exercise on repeat. */
@Composable
fun PitchDetectionTrialCover(onClose: () -> Unit, onChosen: () -> Unit) {
    val exercise = PitchDetectionTrial.exercise ?: return
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        L2STheme {
            val nav = remember { NavStack(TrialRoot) }
            CompositionLocalProvider(LocalNav provides nav) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    PlaybackScreen(exercise, mode = PlaybackMode.PitchDetectionTrial, onTrialExit = onChosen, onBack = onClose)
                }
            }
        }
    }
}
