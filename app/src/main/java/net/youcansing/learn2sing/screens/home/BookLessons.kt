package net.youcansing.learn2sing.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.home.BookLesson
import net.youcansing.learn2sing.home.BookLessonLibrary
import net.youcansing.learn2sing.home.BookLessonProgress
import net.youcansing.learn2sing.home.BookLessonSource
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.store.ExerciseCategoryName
import net.youcansing.learn2sing.ui.BottomBar
import net.youcansing.learn2sing.ui.Chevron
import net.youcansing.learn2sing.ui.FormCell
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.PrimaryButton
import net.youcansing.learn2sing.ui.QueueSkipButton
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.SectionHeader
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette

@Composable
fun BookLessonsScreen(onOpen: (List<String>, Int) -> Unit) {
    val library = BookLessonLibrary.shared
    BookLessonProgress.finished
    var pickedTopic by rememberSaveable { mutableStateOf<String?>(null) }
    val recommended = BookLessonProgress.recommended
    val selectedTopic = pickedTopic ?: recommended?.topic ?: library.topics.firstOrNull()?.id
    val tabsState = rememberLazyListState()
    LaunchedEffect(selectedTopic) {
        val index = library.topics.indexOfFirst { it.id == selectedTopic }
        if (index >= 0) tabsState.animateScrollToItem(maxOf(0, index - 1))
    }
    Screen(title = L("Book Lessons")) { padding ->
        LazyColumn(Modifier.fillMaxSize().background(palette.groupedBackground),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp)) {
            if (recommended != null) {
                item { SectionHeader(ExerciseCategoryName.localized(HomeCategories.recommended)) }
                item {
                    FormCell(true, true) {
                        FormRow(
                            onClick = { onOpen(BookLessonProgress.unfinished.map { it.id }, 0) },
                            help = L("The lesson to read next. Lessons are recommended in an order where each one builds on the ones before. Tap to read it."),
                        ) {
                            Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                library.topic(recommended.topic)?.let {
                                    Text(L(it.name), style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.accent)
                                }
                                Text(L(recommended.title), style = TextStyles.title3, color = palette.label)
                                recommended.paragraphs.firstOrNull()?.let {
                                    Text(L(it), style = TextStyles.subheadline, color = palette.secondaryLabel, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Chevron()
                        }
                    }
                }
            }
            item {
                LazyRow(
                    state = tabsState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(library.topics, key = { _, topic -> topic.id }) { _, topic ->
                        val isSelected = topic.id == selectedTopic
                        Text(
                            L(topic.name),
                            style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isSelected) Color.White else palette.accent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isSelected) palette.accent else palette.accent.copy(alpha = 0.15f))
                                .clickable { pickedTopic = topic.id }
                                .explain(L("A topic the lessons are about. Tap it to list its lessons below."))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            if (selectedTopic != null) {
                val lessons = library.lessons(selectedTopic)
                lessons.forEachIndexed { index, lesson ->
                    item(key = lesson.id) {
                        FormCell(isFirst = index == 0, isLast = index == lessons.lastIndex) {
                            FormRow(
                                onClick = { onOpen(lessons.map { it.id }, index) },
                                help = L("Tap to read this lesson. A check mark means you have already marked it as finished."),
                            ) {
                                Text(L(lesson.title), style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                                if (BookLessonProgress.isFinished(lesson.id)) {
                                    Icon(Icons.Filled.CheckCircle, L("Finished"), tint = palette.accent, modifier = Modifier.size(22.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BookLessonScreen(lesson: BookLesson, onSkip: (() -> Unit)?, onFinish: () -> Unit) {
    Screen(title = L(lesson.title), background = palette.cell) { padding ->
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(L(lesson.title), style = TextStyles.largeTitle, color = palette.label)
                lesson.paragraphs.forEach { paragraph ->
                    Text(L(paragraph), style = TextStyles.body, color = palette.secondaryLabel,
                        modifier = Modifier.explain(L("The lesson itself. The pages its text was adapted from are credited at the bottom.")))
                }
                Column(
                    Modifier.padding(top = 8.dp).explain(L("Where this lesson comes from, and the license it is shared under. Tap a link to open it.")),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(color = palette.separator)
                    lesson.sources.forEach { source ->
                        Text(BookLessonCredit.line(source, palette.accent), style = TextStyles.footnote, color = palette.secondaryLabel)
                    }
                    if (lesson.sources.any { it.isShareAlike }) {
                        Text(BookLessonCredit.licenseLine(palette.accent), style = TextStyles.footnote, color = palette.secondaryLabel)
                    }
                }
            }
            BottomBar {
                PrimaryButton(L("Mark as Finished"), onFinish, Modifier.weight(1f),
                    help = L("Marks this lesson as finished and goes back to the lessons. Once every lesson is finished, the recommendations start again from the first one."))
                if (onSkip != null) {
                    QueueSkipButton(L("Skip Lesson"), L("Leaves this lesson for later and opens the next one."), onSkip)
                }
            }
        }
    }
}

object BookLessonCredit {
    private const val licenseName = "CC BY-SA 4.0"
    private const val licenseURL = "https://creativecommons.org/licenses/by-sa/4.0/"

    fun line(source: BookLessonSource, linkColor: Color): AnnotatedString {
        val text = when (source.kind) {
            "wikipedia" -> L("Adapted from the Wikipedia article “%s”.", source.title)
            "wikibooks" -> L("Adapted from the Wikibooks page “%s”.", source.title)
            else -> L("Adapted from “%s” by the U.S. National Institute on Deafness and Other Communication Disorders (NIDCD), in the public domain.", source.title)
        }
        return linking(source.title, text, source.url, linkColor)
    }

    fun licenseLine(linkColor: Color): AnnotatedString =
        linking(licenseName, L("This lesson is shared under %s.", licenseName), licenseURL, linkColor)

    private fun linking(phrase: String, text: String, url: String, color: Color): AnnotatedString {
        val start = text.indexOf(phrase)
        if (start < 0) return AnnotatedString(text)
        return buildAnnotatedString {
            append(text.substring(0, start))
            withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = color)))) { append(phrase) }
            append(text.substring(start + phrase.length))
        }
    }
}
