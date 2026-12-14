package net.youcansing.learn2sing.profile

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import net.youcansing.learn2sing.core.Defaults

/**
 * How a singer got on with the introduction that the first launch opens by itself: the
 * page it is on or was left on, whether it was watched to the end or closed with the ✕,
 * the pages passed over with its "Skip", and whether it was ever opened again from
 * Settings ▸ Tutorial. What `UserProfile.introTutorial` reports, for the developer's
 * statistics and nothing else. Nothing in the app shows it or acts on it.
 *
 * Only that one showing is described, and once it has been left nothing of it is written
 * again. Kept in the store and restored from the profile backup with the scores, since it
 * is history. Every value is in English and none is ever changed. Read leniently.
 */
data class IntroTutorialRecord(
    /** "completed" or "cancelled"; null while it hasn't been left. */
    val outcome: String? = null,
    /** The `Page` it was left on, or while it hasn't been, the one it is on. */
    val page: String? = null,
    /** The pages left with the "Skip" at the foot of the screen, each once, in order. */
    val skipped: List<String>? = null,
    /** The pages of the vocal range test swiped past. */
    val skippedBySwipe: List<String>? = null,
    /** When the introduction first opened by itself, in whole seconds since 1970. */
    val shownAt: Long? = null,
    /** true once the introduction has been opened from Settings ▸ Tutorial. */
    val repeated: Boolean? = null,
) {
    /** The introduction's pages, by the English titles they were first recorded under. */
    enum class Page(val raw: String) {
        LowestNote("Lowest Note"),
        SingLowestNote("Sing your lowest note"),
        HighestNote("Highest Note"),
        SingHighestNote("Sing your highest note"),
        VocalRange("Your Vocal Range"),
        PracticeGoal("Daily practice goal"),
        Theme("Theme"),
        Exercises("Exercises"),
        Customise("Make it yours"),
        Stuck("Stuck?"),
    }

    enum class Outcome(val raw: String) { Completed("completed"), Cancelled("cancelled") }

    fun toJson(): JsonObject {
        val fields = LinkedHashMap<String, JsonElement>()
        outcome?.let { fields["outcome"] = JsonPrimitive(it) }
        page?.let { fields["page"] = JsonPrimitive(it) }
        skipped?.let { list -> fields["skipped"] = JsonArray(list.map { JsonPrimitive(it) }) }
        skippedBySwipe?.let { list -> fields["skippedBySwipe"] = JsonArray(list.map { JsonPrimitive(it) }) }
        shownAt?.let { fields["shownAt"] = JsonPrimitive(it) }
        repeated?.let { fields["repeated"] = JsonPrimitive(it) }
        return JsonObject(fields)
    }

    /** This install's record with a restored backup's taken in. */
    fun mergedWithRestored(remote: IntroTutorialRecord): IntroTutorialRecord {
        var merged = this
        if (remote.outcome != null) {
            merged = remote
        } else {
            merged = merged.copy(
                page = page ?: remote.page,
                skipped = union(remote.skipped, skipped),
                skippedBySwipe = union(remote.skippedBySwipe, skippedBySwipe),
                shownAt = listOfNotNull(remote.shownAt, shownAt).minOrNull(),
            )
        }
        return merged.copy(repeated = if (repeated == true || remote.repeated == true) true else null)
    }

    companion object {
        const val storageKey = "introTutorial"

        /** Read leniently: a value in a shape this version doesn't know says nothing. */
        fun fromJson(element: JsonElement?): IntroTutorialRecord? {
            val obj = element as? JsonObject ?: return null
            fun string(key: String) = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            fun strings(key: String) = (obj[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            return IntroTutorialRecord(
                outcome = string("outcome"),
                page = string("page"),
                skipped = strings("skipped"),
                skippedBySwipe = strings("skippedBySwipe"),
                shownAt = (obj["shownAt"] as? JsonPrimitive)?.longOrNull,
                repeated = (obj["repeated"] as? JsonPrimitive)?.booleanOrNull,
            )
        }

        val stored: IntroTutorialRecord? get() = fromJson(Defaults.element(storageKey))

        private fun update(change: (IntroTutorialRecord) -> IntroTutorialRecord) {
            val old = stored ?: IntroTutorialRecord()
            val record = change(old)
            if (record == old) return
            Defaults.setElement(storageKey, record.toJson())
        }

        /** The introduction has opened by itself: notes when, the first time. */
        fun noteShown() = update { record ->
            if (record.outcome != null || record.shownAt != null) record
            else record.copy(shownAt = System.currentTimeMillis() / 1000)
        }

        /** The page the introduction has on screen. */
        fun note(page: Page) = update { record ->
            if (record.outcome != null) record else record.copy(page = page.raw)
        }

        /** A page left with "Skip", or swiped past where a swipe does what "Skip" does. */
        fun noteSkip(page: Page, bySwipe: Boolean) = update { record ->
            when {
                record.outcome != null -> record
                bySwipe -> record.copy(skippedBySwipe = union(record.skippedBySwipe, listOf(page.raw)))
                else -> record.copy(skipped = union(record.skipped, listOf(page.raw)))
            }
        }

        /** The introduction has been left, by `outcome`, on `page`. */
        fun noteEnd(outcome: Outcome, page: Page) = update { record ->
            if (record.outcome != null) record else record.copy(outcome = outcome.raw, page = page.raw)
        }

        /** Settings ▸ Tutorial has opened the introduction. */
        fun noteRepeat() = update { it.copy(repeated = true) }

        /** Takes in the record a restored backup brought back. */
        fun restore(remote: IntroTutorialRecord?) {
            remote ?: return
            update { it.mergedWithRestored(remote) }
        }

        private fun union(first: List<String>?, second: List<String>?): List<String>? {
            val pages = ArrayList<String>()
            for (page in (first ?: emptyList()) + (second ?: emptyList())) if (page !in pages) pages += page
            return pages.ifEmpty { null }
        }
    }
}
