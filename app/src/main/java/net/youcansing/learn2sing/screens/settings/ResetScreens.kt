package net.youcansing.learn2sing.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.parseUUID
import net.youcansing.learn2sing.home.BookLessonProgress
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.progress.PracticeLog
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.settings.DeleteEverything
import net.youcansing.learn2sing.settings.ResettableSettings
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.ConfirmDialog
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.LabelRow
import net.youcansing.learn2sing.ui.RowIcon
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.palette

/** The confirmation every reset asks for. */
private class PendingReset(val message: String, val confirmLabel: String, val perform: () -> Unit)

@Composable
private fun ResetConfirmation(pending: PendingReset?, onDismiss: () -> Unit) {
    pending ?: return
    ConfirmDialog(L("This cannot be undone."), pending.message, pending.confirmLabel, destructive = true,
        onDismiss = onDismiss, onConfirm = {
            AppScope.launch {
                delay(350)
                pending.perform()
            }
        })
}

@Composable
private fun DangerRow(title: String, icon: ImageVector, count: Int? = null, enabled: Boolean = true, help: String? = null, onClick: () -> Unit) {
    val active = enabled && (count == null || count > 0)
    FormRow(onClick = if (active) onClick else null, help = help) {
        RowIcon(icon, if (active) palette.destructive else palette.tertiaryLabel)
        Text(title, style = TextStyles.body, color = if (active) palette.destructive else palette.tertiaryLabel, modifier = Modifier.weight(1f))
        count?.let { Text("$it", style = TextStyles.body, color = palette.secondaryLabel) }
    }
}

@Composable
fun ResetSettingsScreen() {
    var pending by remember { mutableStateOf<PendingReset?>(null) }
    SettingsForm(SettingsScreenID.Reset) {
        section {
            hubRow("reset.scores", L("Scores"), Icons.AutoMirrored.Filled.TrendingUp) { SettingsTab.push(SettingsScreenID.ResetScores) }
            hubRow("reset.settings", L("Settings"), Icons.Filled.Settings) { SettingsTab.push(SettingsScreenID.ResetSettings) }
            hubRow("reset.exercises", L("Exercises"), Icons.AutoMirrored.Filled.FormatListBulleted) { SettingsTab.push(SettingsScreenID.ResetExercises) }
            hubRow("reset.home", L("Home"), Icons.Filled.Home) { SettingsTab.push(SettingsScreenID.ResetHome) }
        }
        section {
            row("reset.everything") {
                DangerRow(L("Delete Everything"), Icons.Filled.Delete, help = SettingsCatalog.help("reset.everything")) {
                    pending = PendingReset(
                        L("Everything the four screens above delete, and everything you have on the server with it: your backup, your public profile, the exercises you shared and every like, download and score you sent."),
                        L("Delete")) { AppScope.launch { DeleteEverything.run() } }
                }
            }
        }
    }
    ResetConfirmation(pending) { pending = null }
}

@Composable
fun ScoresResetScreen() {
    var pending by remember { mutableStateOf<PendingReset?>(null) }
    ScoreHistory.revision
    val scored = ExerciseStore.exercises.mapNotNull { exercise ->
        val count = ScoreHistory.entries(exercise.id).size
        if (count > 0) Triple(exercise.id, exercise.localizedName, count) else null
    }
    SettingsForm(SettingsScreenID.ResetScores) {
        section(L("Recorded Scores"), key = "section.reset.scores") {
            if (scored.isEmpty()) row { LabelRow(L("No scores have been recorded yet."), titleColor = palette.secondaryLabel) }
            scored.forEach { (id, name, count) ->
                row(id) {
                    LabelRow(name, value = "$count", chevron = false,
                        help = L("Deletes the scores recorded for this exercise. The exercise itself is kept.")) {
                        pending = PendingReset(L("The scores recorded for “%s” will be deleted.", name), L("Delete")) {
                            ScoreHistory.delete(id)
                            CommunitySync.deletePlayEvents(listOf(id))
                        }
                    }
                }
            }
        }
        section {
            row("reset.scores.all") {
                DangerRow(L("Delete All Scores"), Icons.Filled.Delete, enabled = scored.isNotEmpty(), help = SettingsCatalog.help("reset.scores.all")) {
                    pending = PendingReset(L("The scores recorded for every exercise will be deleted."), L("Delete")) {
                        val ids = ScoreHistory.all().keys.mapNotNull { parseUUID(it) }
                        ScoreHistory.deleteAll()
                        CommunitySync.deletePlayEvents(ids)
                    }
                }
            }
        }
    }
    ResetConfirmation(pending) { pending = null }
}

@Composable
fun SettingsResetScreen() {
    var pending by remember { mutableStateOf<PendingReset?>(null) }
    val icons = mapOf(
        ResettableSettings.Profile to Icons.Filled.Person, ResettableSettings.Audio to Icons.Filled.RestartAlt,
        ResettableSettings.Voice to Icons.Filled.Person, ResettableSettings.Visuals to Icons.Filled.Star,
        ResettableSettings.HomeTab to Icons.Filled.Home, ResettableSettings.ExercisesTab to Icons.AutoMirrored.Filled.ListAlt,
        ResettableSettings.Language to Icons.Filled.Settings,
    )
    SettingsForm(SettingsScreenID.ResetSettings) {
        section(L("Categories"), key = "section.reset.categories") {
            ResettableSettings.entries.forEach { category ->
                row(SettingsCatalog.resetCategoryKey(category)) {
                    LabelRow(category.title, icon = settingsCategoryIcon(category), chevron = false, help = category.help) {
                        pending = PendingReset(L("The settings under “%s” go back to how the app started out.", category.title), L("Reset")) {
                            category.reset()
                        }
                    }
                }
            }
        }
        section {
            row("reset.settings.all") {
                DangerRow(L("Reset All Settings"), Icons.AutoMirrored.Filled.Undo, help = SettingsCatalog.help("reset.settings.all")) {
                    pending = PendingReset(L("Every setting in the app goes back to how it started out."), L("Reset")) {
                        ResettableSettings.entries.forEach { it.reset() }
                    }
                }
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") icons
    ResetConfirmation(pending) { pending = null }
}

private fun settingsCategoryIcon(category: ResettableSettings): ImageVector = when (category) {
    ResettableSettings.Profile -> Icons.Filled.Person
    ResettableSettings.Audio -> Icons.AutoMirrored.Filled.VolumeUp
    ResettableSettings.Voice -> Icons.Filled.RecordVoiceOver
    ResettableSettings.Visuals -> Icons.Filled.Palette
    ResettableSettings.HomeTab -> Icons.Filled.Home
    ResettableSettings.ExercisesTab -> Icons.Filled.LibraryMusic
    ResettableSettings.Language -> Icons.Filled.Public
}

@Composable
fun ExercisesResetScreen() {
    var pending by remember { mutableStateOf<PendingReset?>(null) }
    ExerciseStore.exercises
    ExerciseStore.patternRevision
    val changed = ExerciseStore.changedBundledIDs.map { id ->
        val current = ExerciseStore.exercise(id)
        if (current != null) Triple(id, current.localizedName, false)
        else Triple(id, ExerciseStore.bundledOriginal(id)?.localizedName ?: "", true)
    }
    SettingsForm(SettingsScreenID.ResetExercises) {
        section(L("Your Exercises"), key = "section.reset.yourExercises") {
            row("reset.exercises.own") {
                DangerRow(L("Delete Own Exercises"), Icons.Filled.Person, ExerciseStore.ownExerciseIDs.size, help = SettingsCatalog.help("reset.exercises.own")) {
                    pending = PendingReset(L("Every exercise you created yourself will be deleted, along with its MIDI pattern and scores."), L("Delete")) {
                        ExerciseStore.deleteOwnExercises()
                    }
                }
            }
            row("reset.exercises.downloaded") {
                DangerRow(L("Delete Downloaded Exercises"), Icons.Filled.Groups, ExerciseStore.downloadedExerciseIDs.size,
                    help = SettingsCatalog.help("reset.exercises.downloaded")) {
                    pending = PendingReset(L("Every exercise you downloaded from the Community tab will be deleted, along with its MIDI pattern and scores."), L("Delete")) {
                        ExerciseStore.deleteDownloadedExercises()
                    }
                }
            }
        }
        section(L("Bundled Exercises"), key = "section.reset.bundledExercises") {
            if (changed.isEmpty()) row { LabelRow(L("You haven't changed any of the exercises that came with the app."), titleColor = palette.secondaryLabel) }
            changed.forEach { (id, name, deleted) ->
                row(id) {
                    LabelRow(name, value = if (deleted) L("Deleted") else null, chevron = false,
                        help = L("Puts this exercise back to how it came with the app, undoing your edits to its settings and its MIDI pattern.")) {
                        pending = PendingReset(L("“%s” goes back to how it came with the app.", name), L("Revert")) { ExerciseStore.revertBundled(id) }
                    }
                }
            }
            row("reset.exercises.bundled") {
                DangerRow(L("Revert All Bundled Exercises"), Icons.AutoMirrored.Filled.Undo, enabled = changed.isNotEmpty(),
                    help = SettingsCatalog.help("reset.exercises.bundled")) {
                    pending = PendingReset(L("Every exercise that came with the app goes back to how it shipped, and any you deleted come back."), L("Revert")) {
                        ExerciseStore.revertAllBundled()
                    }
                }
            }
        }
    }
    ResetConfirmation(pending) { pending = null }
}

@Composable
fun HomeResetScreen() {
    var pending by remember { mutableStateOf<PendingReset?>(null) }
    PracticeLog.revision
    val practiceDays = PracticeLog.all().size
    SettingsForm(SettingsScreenID.ResetHome) {
        section {
            row("reset.home.favourites") {
                DangerRow(L("Clear Favorites"), Icons.Filled.Star, ExerciseStore.favourites.size, help = SettingsCatalog.help("reset.home.favourites")) {
                    pending = PendingReset(L("The Home tab's “Favorites” list will be emptied. The exercises in it are kept."), L("Delete")) { ExerciseStore.clearFavourites() }
                }
            }
            row("reset.home.routines") {
                DangerRow(L("Delete Routines"), Icons.AutoMirrored.Filled.FormatListBulleted, ExerciseStore.routines.size, help = SettingsCatalog.help("reset.home.routines")) {
                    pending = PendingReset(L("Every routine will be deleted. The exercises they were made of are kept."), L("Delete")) { ExerciseStore.clearRoutines() }
                }
            }
            row("reset.home.recent") {
                DangerRow(L("Clear Recently Played"), Icons.Filled.History, ExerciseStore.recentlyPlayed.size, help = SettingsCatalog.help("reset.home.recent")) {
                    pending = PendingReset(L("Your play history will be forgotten, emptying the Home tab's “Recent” list."), L("Delete")) { ExerciseStore.clearPlayHistory() }
                }
            }
            row("reset.home.practice") {
                DangerRow(L("Clear Practice Time"), Icons.Filled.CalendarMonth, practiceDays, help = SettingsCatalog.help("reset.home.practice")) {
                    pending = PendingReset(L("Your practice time will be forgotten, emptying the Home tab's “Time Spent Singing”."), L("Delete")) { PracticeLog.deleteAll() }
                }
            }
            row("reset.home.lessons") {
                DangerRow(L("Clear Finished Lessons"), Icons.Filled.MenuBook, BookLessonProgress.finishedCount, help = SettingsCatalog.help("reset.home.lessons")) {
                    pending = PendingReset(L("Every book lesson will be marked as unfinished again, and the Home tab's “Book Lessons” will recommend from the first lesson."), L("Delete")) {
                        BookLessonProgress.clear()
                    }
                }
            }
        }
    }
    ResetConfirmation(pending) { pending = null }
}
