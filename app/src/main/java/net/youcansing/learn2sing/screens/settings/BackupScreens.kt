package net.youcansing.learn2sing.screens.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseBundle
import net.youcansing.learn2sing.model.minimumPublicDuration
import net.youcansing.learn2sing.store.BackupImportDemotions
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.ui.ButtonRow
import net.youcansing.learn2sing.ui.ExerciseList
import net.youcansing.learn2sing.ui.ExerciseListRow
import net.youcansing.learn2sing.ui.ExerciseListSection
import net.youcansing.learn2sing.ui.LocalNav
import net.youcansing.learn2sing.ui.MessageDialog
import net.youcansing.learn2sing.ui.PrimaryButton
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import java.io.File
import java.util.UUID

@Composable
fun BackupSettingsScreen() {
    val context = LocalContext.current
    var alert by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        val bundle = text?.let { ExerciseStore.decodeBundle(it) }
        when {
            bundle == null -> alert = L("That file could not be imported.")
            bundle.exercises.isEmpty() -> alert = L("That file holds no exercises.")
            else -> SettingsTab.nav.push(SettingsRoute.BackupImport(bundle.deduplicated))
        }
    }
    SettingsForm(SettingsScreenID.Backup) {
        section(L("Exercises"), key = "section.backup.exercises") {
            row("backup.export") {
                ButtonRow(L("Export Exercises"), { SettingsTab.nav.push(SettingsRoute.BackupExport) }, icon = Icons.Filled.Upload,
                    help = SettingsCatalog.help("backup.export"))
            }
            row("backup.import") {
                ButtonRow(L("Import Exercises"), { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    icon = Icons.Filled.Download, help = SettingsCatalog.help("backup.import"))
            }
        }
    }
    alert?.let { MessageDialog(L("Exercises"), it, onDismiss = { alert = null }) }
}

/** The library with a tick per exercise and the action under it. */
@Composable
private fun BackupSelectionScreen(
    title: String,
    sections: List<ExerciseListSection>,
    selectedCount: Int,
    totalCount: Int,
    note: String? = null,
    actionTitle: String,
    actionHelp: String,
    onAction: () -> Unit,
    onToggle: (UUID) -> Unit,
    onToggleCollapse: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
) {
    val everything = selectedCount == totalCount
    Screen(title = title) { padding ->
        Column(Modifier.fillMaxSize()) {
            ExerciseList(sections = sections, modifier = Modifier.weight(1f), contentPadding = padding,
                onSelect = { id, _ -> onToggle(id) }, onToggleCollapse = onToggleCollapse)
            Column(
                Modifier.fillMaxWidth().background(palette.material).navigationBarsPadding()
                    .padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                note?.let { Text(it, style = TextStyles.footnote, color = palette.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L("%1\$d of %2\$d selected", selectedCount, totalCount), style = TextStyles.footnote, color = palette.secondaryLabel)
                    Spacer(Modifier.weight(1f))
                    if (totalCount > 0) {
                        Text(if (everything) L("Deselect All") else L("Select All"),
                            style = TextStyles.footnote.copy(fontWeight = FontWeight.SemiBold), color = palette.accent,
                            modifier = Modifier.clickable { onSelectAll(!everything) }
                                .explain(L("Checks every exercise at once, or clears them all.")))
                    }
                }
                PrimaryButton(actionTitle, onAction, Modifier.fillMaxWidth(), enabled = selectedCount > 0, help = actionHelp)
            }
        }
    }
}

private fun librarySections(selected: (UUID) -> Boolean, collapsed: Set<String>): List<ExerciseListSection> {
    val exercises = ExerciseStore.exercises
    val categories = ExerciseStore.categories
    fun rows(list: List<Exercise>) = list.map { ExerciseListRow(it, ExerciseStore.notes(it.id), isSelected = selected(it.id)) }
    return buildList {
        for (category in categories) {
            val items = exercises.filter { it.category == category }
            val isCollapsed = category in collapsed
            add(ExerciseListSection(category, isCollapsed, items.size, if (isCollapsed) emptyList() else rows(items)))
        }
        val uncategorized = exercises.filter { it.category.isEmpty() || it.category !in categories }
        if (uncategorized.isNotEmpty()) add(ExerciseListSection("", false, uncategorized.size, rows(uncategorized)))
    }
}

@Composable
fun ExerciseExportSelectionScreen() {
    val context = LocalContext.current
    var excluded by remember { mutableStateOf(setOf<UUID>()) }
    var collapsed by rememberSaveable { mutableStateOf(setOf<String>()) }
    var failure by remember { mutableStateOf<String?>(null) }
    val all = ExerciseStore.exercises.map { it.id }.toSet()
    val selected = all - excluded
    BackupSelectionScreen(
        title = L("Export Exercises"),
        sections = librarySections({ it !in excluded }, collapsed),
        selectedCount = selected.size,
        totalCount = all.size,
        actionTitle = L("Export"),
        actionHelp = L("Writes the checked exercises to a file and opens the share sheet, where you can send it, copy it, or save it to Files."),
        onAction = {
            runCatching {
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                val file = File(dir, L("Learn2Sing Exercises") + ".json")
                file.writeText(ExerciseStore.exportData(selected))
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, L("Export Exercises")))
            }.onFailure { failure = L("Export failed: %s", it.localizedMessage ?: "") }
        },
        onToggle = { id -> excluded = if (id in excluded) excluded - id else excluded + id },
        onToggleCollapse = { c -> collapsed = if (c in collapsed) collapsed - c else collapsed + c },
        onSelectAll = { everything -> excluded = if (everything) emptySet() else all },
    )
    failure?.let { MessageDialog(L("Exercises"), it, onDismiss = { failure = null }) }
}

@Composable
fun ExerciseImportSelectionScreen(bundle: ExerciseBundle) {
    val nav = LocalNav.current
    var excluded by remember { mutableStateOf(setOf<UUID>()) }
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    var madePrivate by remember { mutableStateOf<BackupImportDemotions?>(null) }
    val library = ExerciseStore.exercises.map { it.id }.toSet()
    val newOnes = bundle.exercises.filter { it.id !in library }
    val known = bundle.exercises.filter { it.id in library }
    val all = bundle.exercises.map { it.id }.toSet()
    val selected = all - excluded
    fun section(id: String, name: String, exercises: List<Exercise>): ExerciseListSection {
        val isCollapsed = id in collapsed
        return ExerciseListSection(id, isCollapsed, exercises.size,
            if (isCollapsed) emptyList() else exercises.map { ExerciseListRow(it, bundle.notes(it.id) ?: emptyList(), isSelected = it.id !in excluded) },
            displayName = name)
    }
    val sections = buildList {
        if (newOnes.isNotEmpty()) add(section("new", L("New Exercises"), newOnes))
        if (known.isNotEmpty()) add(section("known", L("Already in Your Library"), known))
    }
    fun finish() {
        ToastCenter.show(L("Exercises Imported!"))
        nav.pop()
    }
    BackupSelectionScreen(
        title = L("Import Exercises"),
        sections = sections,
        selectedCount = selected.size,
        totalCount = all.size,
        note = if (known.isEmpty()) null else L("Checked exercises you already have are replaced by the version in this file."),
        actionTitle = L("Import"),
        actionHelp = L("Adds the checked new exercises to your library and updates the checked ones it already has. Everything left unchecked is ignored."),
        onAction = {
            if (selected.isEmpty()) return@BackupSelectionScreen
            val demotions = ExerciseStore.importBackup(bundle.filtered(selected))
            if (demotions.count == 0) finish() else madePrivate = demotions
        },
        onToggle = { id -> excluded = if (id in excluded) excluded - id else excluded + id },
        onToggleCollapse = { c -> collapsed = if (c in collapsed) collapsed - c else collapsed + c },
        onSelectAll = { everything -> excluded = if (everything) emptySet() else all },
    )
    madePrivate?.let { demotions ->
        val parts = mutableListOf(if (demotions.count == 1)
            L("This exercise was public, but its imported version doesn't meet the rules for public exercises, so it is now private. You can find it on the Exercises tab.")
        else L("These exercises were public, but their imported versions don't meet the rules for public exercises, so they are now private. You can find them on the Exercises tab."))
        val minimum = android.icu.text.MeasureFormat.getInstance(LanguageManager.language.locale, android.icu.text.MeasureFormat.FormatWidth.WIDE)
            .format(android.icu.util.Measure(minimumPublicDuration.toInt(), android.icu.util.MeasureUnit.SECOND))
        fun group(heading: String, names: List<String>) {
            if (names.isNotEmpty()) parts += (listOf(heading) + names.map { "• $it" }).joinToString("\n")
        }
        group(L("Shorter than %s, counting all repetitions:", minimum), demotions.tooShort)
        group(L("Name already used by another of your public exercises:"), demotions.nameTaken)
        MessageDialog(if (demotions.count == 1) L("Exercise Made Private") else L("Exercises Made Private"),
            parts.joinToString("\n\n"), onDismiss = {
                madePrivate = null
                finish()
            })
    }
}
