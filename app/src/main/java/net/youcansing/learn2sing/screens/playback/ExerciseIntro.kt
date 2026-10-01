package net.youcansing.learn2sing.screens.playback

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.PublicIdentifier
import net.youcansing.learn2sing.core.boolPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.FavouriteDisplay
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.screens.community.CommunityReport
import net.youcansing.learn2sing.screens.community.CommunityReportSheet
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.store.localizedDetails
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.BottomBar
import net.youcansing.learn2sing.ui.DifficultyStars
import net.youcansing.learn2sing.ui.HelpCenter
import net.youcansing.learn2sing.ui.PrimaryButton
import net.youcansing.learn2sing.ui.QueuePosition
import net.youcansing.learn2sing.ui.QueueSkipButton
import net.youcansing.learn2sing.ui.ScoreHistoryChart
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.difficultyTint
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.ui.scoreChartSurface
import java.text.NumberFormat
import java.util.UUID
import kotlin.math.roundToInt

/** The screen before an exercise plays: its name, maker, difficulty and description,
 *  likes and downloads for a community one, and Start. */
@Composable
fun ExerciseIntroScreen(
    exercise: Exercise,
    showsDifficulty: Boolean = true,
    likeID: UUID? = null,
    showsFavourite: Boolean = false,
    uploaderName: String = "",
    onSelectUploader: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onSkip: (() -> Unit)? = null,
    queuePosition: QueuePosition? = null,
    onStart: () -> Unit,
) {
    val counts = CommunitySync.counts
    val publicExerciseID = remember(likeID, exercise.id) { likeID ?: PublicIdentifier.exercise(exercise.id) }
    val difficulty = if (showsDifficulty) counts.difficulties[publicExerciseID] else null
    var showScore by rememberSaveable { mutableStateOf(false) }
    var isDownloaded by rememberSaveable { mutableStateOf(false) }
    var isReporting by remember { mutableStateOf(false) }
    val entries = remember(ScoreHistory.revision, exercise.id) { ScoreHistory.entries(exercise.id) }
    val report = likeID?.let {
        CommunityReport.Exercise(it, exercise.name, CommunitySync.uploaderID(it), uploaderName)
    }
    val compact = LocalConfiguration.current.screenHeightDp < 500
    val details = exercise.localizedDetails.trim()

    LaunchedEffect(likeID) { likeID?.let { CommunitySync.refreshSummary(it) } }
    LaunchedEffect(publicExerciseID) { if (showsDifficulty) CommunitySync.refreshDifficulty(publicExerciseID) }

    Screen(
        title = exercise.localizedName,
        background = palette.cell,
        actions = {
            if (entries.isNotEmpty()) {
                IconButton(onClick = { showScore = !showScore },
                    modifier = Modifier.explain(L("Shows how you have scored on this exercise so far, as a chart under the description."))) {
                    Icon(Icons.AutoMirrored.Filled.ShowChart, L("See Score"))
                }
            }
            if (onSettings != null) {
                IconButton(onClick = onSettings,
                    modifier = Modifier.explain(L("Opens this exercise's settings: its name, tempo, repetitions and notes."))) {
                    Icon(Icons.Filled.Tune, L("Settings"))
                }
            }
            if (report != null && !report.isOwn) {
                IconButton(onClick = { isReporting = true }, modifier = Modifier.explain(report.buttonHelp)) {
                    Icon(Icons.Filled.Flag, L("Report"))
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding())
                    .padding(16.dp)
                    .animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(exercise.localizedName, style = TextStyles.largeTitle, color = palette.label)
                if (uploaderName.isNotEmpty() && onSelectUploader != null) {
                    Row(
                        Modifier
                            .clickable(onClick = onSelectUploader)
                            .explain(L("Who made this exercise. Tap to open their profile and see their other public exercises.")),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(L("Created by:"), style = TextStyles.subheadline, color = palette.secondaryLabel)
                        Text(uploaderName, style = TextStyles.subheadline, color = palette.accent)
                    }
                }
                difficulty?.let { DifficultyRow(it) }
                Text(details.ifEmpty { L("No description.") }, style = TextStyles.body, color = palette.secondaryLabel,
                    modifier = Modifier.explain(L("What to do in this exercise. Whoever made it writes this in the exercise's settings.")))
                AnimatedVisibility(showScore) {
                    ScoreHistoryChart(
                        entries, palette.accent,
                        Modifier
                            .fillMaxWidth()
                            .height(if (compact) 200.dp else 416.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(scoreChartSurface())
                            .padding(16.dp),
                    )
                }
            }

            if (likeID != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val downloads = counts.downloadCounts[likeID] ?: 0
                    Row(
                        Modifier.explain(L("How many times this exercise has been downloaded.")).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Outlined.ArrowCircleDown, L("Downloads"), tint = palette.secondaryLabel, modifier = Modifier.size(20.dp))
                        Text(NumberFormat.getIntegerInstance().format(downloads), style = TextStyles.headline, color = palette.secondaryLabel)
                    }
                    Spacer(Modifier.weight(1f))
                    LikeButton(likeID)
                }
            } else if (showsFavourite) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
                    Spacer(Modifier.weight(1f))
                    FavouriteButton(exercise.id)
                }
            }

            if (onDownload != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp)
                        .heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accent.copy(alpha = 0.15f))
                        .clickable(enabled = !isDownloaded) {
                            onDownload()
                            isDownloaded = true
                        }
                        .explain(L("Copies this exercise into your own library, where you can change it and keep your scores for it."))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (isDownloaded) Icons.Filled.Check else Icons.Outlined.ArrowCircleDown, null,
                        tint = palette.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(if (isDownloaded) L("Added to Exercises") else L("Download"), style = TextStyles.headline, color = palette.accent)
                }
            }

            BottomBar {
                PrimaryButton(queuePosition?.title(L("Start")) ?: L("Start"), onStart, Modifier.weight(1f),
                    help = L("Begins the exercise. Sing along with the notes as they scroll past, and you get a score at the end."))
                if (onSkip != null) {
                    QueueSkipButton(L("Skip Exercise"), L("Leaves this exercise unsung and moves on to the next one in the queue."), onSkip)
                }
            }
        }
    }

    if (isReporting && report != null) CommunityReportSheet(report) { isReporting = false }
}

@Composable
private fun DifficultyRow(difficulty: Double) {
    val hardness = 1 - difficulty / 100
    var bounds by remember { mutableStateOf(IntRect.Zero) }
    val dark = palette.isDark
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Row(
            Modifier
                .onGloballyPositioned {
                    val p = it.positionInWindow()
                    bounds = IntRect(IntOffset(p.x.toInt(), p.y.toInt()), it.size)
                }
                .clickable {
                    HelpCenter.show("${(hardness.coerceIn(0.0, 1.0) * 100).roundToInt()}/100", bounds)
                }
                .explain(L("How hard this exercise turns out to be, worked out from everyone's scores on it. Five stars is the hardest.")),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(L("Difficulty:"), style = TextStyles.subheadline, color = palette.secondaryLabel)
            DifficultyStars(hardness, starSize = 15.dp)
        }
    }
    @Suppress("UNUSED_EXPRESSION") difficultyTint(hardness, dark)
}

@Composable
private fun LikeButton(likeID: UUID) {
    val counts = CommunitySync.counts
    val isLiked = likeID in counts.likedExerciseIDs
    val count = counts.likeCounts[likeID] ?: 0
    Row(
        Modifier
            .clip(CircleShape)
            .background(palette.tertiaryFill)
            .clickable { CommunitySync.toggleLike(likeID) }
            .explain(L("Tap the heart to like this exercise. The number is how many users have."))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            if (isLiked) L("Unlike") else L("Like"),
            tint = if (isLiked) palette.destructive else palette.secondaryLabel, modifier = Modifier.size(20.dp))
        Text(NumberFormat.getIntegerInstance().format(count), style = TextStyles.headline,
            color = if (isLiked) palette.destructive else palette.secondaryLabel)
    }
}

@Composable
private fun FavouriteButton(id: UUID) {
    val isFavourite = id in ExerciseStore.favourites
    val marks by boolPref(FavouriteDisplay.marksKey, FavouriteDisplay.defaultMarks)
    val onTop by boolPref(FavouriteDisplay.onTopKey, FavouriteDisplay.defaultOnTop)
    Box(
        Modifier
            .clip(CircleShape)
            .background(palette.tertiaryFill)
            .clickable { ExerciseStore.toggleFavourite(id) }
            .explain(if (FavouriteDisplay.holdsOnTop(marks, onTop))
                L("Tap the star to make this exercise a favorite. Favorites come first in their category on the Exercises tab and fill the Home tab's “Favorites”.")
            else L("Tap the star to make this exercise a favorite. Favorites fill the Home tab's “Favorites”."))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Icon(if (isFavourite) Icons.Filled.Star else Icons.Filled.StarBorder,
            if (isFavourite) L("Remove Favorite") else L("Favorite"),
            tint = if (isFavourite) palette.accent else palette.secondaryLabel, modifier = Modifier.size(20.dp))
    }
}
