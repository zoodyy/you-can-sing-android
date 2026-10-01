package net.youcansing.learn2sing.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.util.Locale
import java.util.UUID

/** The JSON settings every document in the app is read and written with. Unknown keys
 *  are skipped and missing ones take their defaults, so documents written by another
 *  version — or by the iOS app — still decode. */
val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
}

/** A pretty-printed variant for the files people may open themselves (exports). */
val PrettyJson = Json(AppJson) {
    prettyPrint = true
    prettyPrintIndent = "  "
}

/** `element` with every object's keys in sorted order — the JSON Swift's `.sortedKeys`
 *  writes. Used wherever an unchanged document has to encode byte for byte the same way
 *  twice, so a skip-if-unchanged comparison can be trusted. */
fun sortedKeys(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> JsonObject(element.toSortedMap().mapValues { sortedKeys(it.value) }.toMap(LinkedHashMap()))
    is JsonArray -> JsonArray(element.map { sortedKeys(it) })
    else -> element
}

/** Encodes `value` with sorted keys, compactly. */
fun <T> encodeSorted(serializer: KSerializer<T>, value: T): String =
    AppJson.encodeToString(JsonElement.serializer(), sortedKeys(AppJson.encodeToJsonElement(serializer, value)))

/** Swift's JSONEncoder writes a whole double without its fraction (`120`, not `120.0`).
 *  Not needed for the iOS app to read what this one writes — it accepts both — but kept
 *  so the documents both apps upload look the same. */
fun numberElement(value: Double): JsonPrimitive =
    if (value == Math.floor(value) && !value.isInfinite() && Math.abs(value) < 1e15) {
        JsonPrimitive(value.toLong())
    } else JsonPrimitive(value)

fun JsonPrimitive.asDouble(): Double? = doubleOrNull ?: longOrNull?.toDouble()

// MARK: - UUIDs

/** Parses a UUID string case-insensitively, as Swift's `UUID(uuidString:)` does. */
fun parseUUID(text: String?): UUID? = text?.let { runCatching { UUID.fromString(it.trim()) }.getOrNull() }

/** The upper-case form Swift's `uuidString` produces: what the iOS app keys its maps
 *  and storage by, so files moving between the two apps line up. */
val UUID.upper: String get() = toString().uppercase(Locale.ROOT)
val UUID.lower: String get() = toString().lowercase(Locale.ROOT)
