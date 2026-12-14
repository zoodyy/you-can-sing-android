package net.youcansing.learn2sing.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.TextLimit
import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.store.ExerciseCategoryName
import net.youcansing.learn2sing.store.ExerciseStore

/** The button that downloads a community exercise into the singer's own Exercises tab,
 *  into a category picked with [AddToExercisesSheet]. */
@Composable
fun AddToExercisesButton(isAdded: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tint = if (isAdded) palette.secondaryLabel else palette.accent
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.15f))
            .clickable(enabled = !isAdded, onClick = onClick)
            .explain(L("Downloads this exercise to your Exercises tab, into a category you pick. There you can sing it offline, change it and keep your scores for it."))
            .padding(14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (isAdded) Icons.Filled.Check else Icons.Outlined.ArrowCircleDown, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (isAdded) L("Added to Exercises") else L("Add to Exercises"), style = TextStyles.headline, color = tint)
    }
}

/**
 * Picks the category a downloaded exercise goes into: one of the Exercises tab's, with how
 * many it holds, or a new one named here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToExercisesSheet(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isNaming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val categories = ExerciseStore.categories
    val counts = ExerciseStore.exercises.groupingBy { it.category }.eachCount()

    /** The category a typed name means: an existing one, whatever its case or language,
     *  or a new one; null for a blank name. */
    fun category(named: String): String? {
        val name = named.limited(TextLimit.categoryName).trim()
        if (name.isEmpty()) return null
        return categories.firstOrNull { category ->
            listOf(category, ExerciseCategoryName.localized(category)).any { it.equals(name, ignoreCase = true) }
        } ?: name
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = palette.groupedBackground) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Box(Modifier.fillMaxWidth().height(48.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterStart)
                    .explain(L("Closes this without adding the exercise."))) {
                    Text(L("Cancel"), style = TextStyles.body, color = palette.accent)
                }
                Text(L("Choose a Category"), style = TextStyles.headline, color = palette.label, modifier = Modifier.align(Alignment.Center))
                IconButton(onClick = { newName = ""; isNaming = true }, modifier = Modifier.align(Alignment.CenterEnd)
                    .explain(L("Creates a new category on your Exercises tab, with a name you choose, and adds the exercise to it."))) {
                    Icon(Icons.Outlined.CreateNewFolder, L("New Category"), tint = palette.accent)
                }
            }
            Column(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.cell)
                    .verticalScroll(rememberScrollState())
            ) {
                categories.forEachIndexed { index, category ->
                    if (index > 0) Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(palette.separator))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onPick(category) }
                            .explain(L("Adds the exercise to this category on your Exercises tab. The number is how many exercises it already holds."))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ExerciseCategoryName.localized(category), style = TextStyles.body, color = palette.label,
                            modifier = Modifier.weight(1f))
                        Text("(${counts[category] ?: 0})", style = TextStyles.body, color = palette.secondaryLabel)
                    }
                }
            }
        }
    }
    if (isNaming) {
        AlertDialog(
            onDismissRequest = { isNaming = false },
            title = { Text(L("New Category")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(L("Enter a name for the new category. The exercise will be added to it."))
                    OutlinedTextField(newName, { newName = it.limited(TextLimit.categoryName) },
                        placeholder = { Text(L("Name")) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    category(newName)?.let { isNaming = false; onPick(it) }
                }, enabled = category(newName) != null) { Text(L("Create")) }
            },
            dismissButton = { TextButton(onClick = { isNaming = false }) { Text(L("Cancel")) } },
            containerColor = if (palette.isDark) palette.cell else Color.White,
        )
    }
}
