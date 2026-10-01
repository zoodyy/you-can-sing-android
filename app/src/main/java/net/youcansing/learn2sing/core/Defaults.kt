package net.youcansing.learn2sing.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.concurrent.Executors

/**
 * The app's key-value store — the Android counterpart of `UserDefaults`, which the iOS
 * app keeps nearly all of its state in: settings, the exercise library, patterns, scores.
 *
 * Kept as one JSON document in the app's files directory with an in-memory copy, so a
 * read is a map lookup and every value keeps the type it was written with (a double stays
 * a double, a list of strings a list). Writes go to memory at once and to disk shortly
 * after, off the main thread, in one atomic file replacement — and straight away when the
 * app goes to the background (see `flush`).
 *
 * Every change is announced, per key and as a whole: the screens observe the keys they
 * draw from (see `PrefState`), and the profile backup listens to all of them the way the
 * iOS one listens to `UserDefaults.didChangeNotification`.
 */
object Defaults {
    private lateinit var file: File
    private val lock = Any()
    private val values = HashMap<String, JsonElement>()
    private val versions = HashMap<String, MutableIntState>()
    private val globalListeners = mutableListOf<(String) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "defaults-writer") }
    @Volatile private var writeScheduled = false
    @Volatile private var dirty = false

    fun init(context: Context) {
        file = File(context.filesDir, "defaults.json")
        if (file.exists()) {
            runCatching {
                val root = AppJson.parseToJsonElement(file.readText()) as JsonObject
                synchronized(lock) { values.putAll(root) }
            }
        }
    }

    // MARK: - Reading

    fun contains(key: String): Boolean = synchronized(lock) { values.containsKey(key) }

    fun element(key: String): JsonElement? = synchronized(lock) { values[key] }

    fun string(key: String): String? =
        (element(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun bool(key: String): Boolean? = (element(key) as? JsonPrimitive)?.booleanOrNull

    fun int(key: String): Int? {
        val p = element(key) as? JsonPrimitive ?: return null
        return p.intOrNull ?: p.doubleOrNull?.toInt()
    }

    fun long(key: String): Long? {
        val p = element(key) as? JsonPrimitive ?: return null
        return p.longOrNull ?: p.doubleOrNull?.toLong()
    }

    fun double(key: String): Double? = (element(key) as? JsonPrimitive)?.doubleOrNull

    fun stringList(key: String): List<String>? =
        (element(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }

    /** Every key currently stored — what `UserDefaults.dictionaryRepresentation` is
     *  used for (finding every `scores_…` history). */
    fun keys(): List<String> = synchronized(lock) { values.keys.toList() }

    // MARK: - Writing

    fun set(key: String, value: String?) = put(key, value?.let { JsonPrimitive(it) })
    fun set(key: String, value: Boolean) = put(key, JsonPrimitive(value))
    fun set(key: String, value: Int) = put(key, JsonPrimitive(value))
    fun set(key: String, value: Long) = put(key, JsonPrimitive(value))
    fun set(key: String, value: Double) = put(key, JsonPrimitive(value))
    fun setStringList(key: String, value: List<String>) =
        put(key, JsonArray(value.map { JsonPrimitive(it) }))

    fun setElement(key: String, value: JsonElement?) = put(key, value)

    fun remove(key: String) = put(key, null)

    private fun put(key: String, value: JsonElement?) {
        val changed = synchronized(lock) {
            val old = values[key]
            if (value == null || value is JsonNull) {
                if (old == null) false else { values.remove(key); true }
            } else {
                if (old == value) false else { values[key] = value; true }
            }
        }
        if (!changed) return
        scheduleWrite()
        announce(key)
    }

    // MARK: - Observation

    /** The version counter Compose reads to observe `key`. */
    fun version(key: String): MutableIntState = synchronized(lock) {
        versions.getOrPut(key) { mutableIntStateOf(0) }
    }

    fun addGlobalListener(listener: (String) -> Unit) {
        synchronized(globalListeners) { globalListeners += listener }
    }

    private fun announce(key: String) {
        val notify = Runnable {
            version(key).intValue += 1
            val listeners = synchronized(globalListeners) { globalListeners.toList() }
            listeners.forEach { it(key) }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) notify.run() else mainHandler.post(notify)
    }

    // MARK: - Persistence

    private fun scheduleWrite() {
        dirty = true
        if (writeScheduled) return
        writeScheduled = true
        mainHandler.postDelayed({
            writeScheduled = false
            writer.execute { writeNow() }
        }, 300)
    }

    /** Writes any pending change straight away. Called as the app leaves the foreground,
     *  where it may be ended without another word. */
    fun flush() {
        if (!dirty) return
        writer.execute { writeNow() }
    }

    private fun writeNow() {
        if (!dirty) return
        dirty = false
        val snapshot = synchronized(lock) { JsonObject(HashMap(values)) }
        runCatching {
            val temp = File(file.parentFile, "defaults.json.tmp")
            temp.writeText(AppJson.encodeToString(JsonObject.serializer(), snapshot))
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        }
    }
}

/**
 * A stored setting as Compose state — the `@AppStorage` of this app. Reading it inside a
 * composable subscribes to the key, so the screen redraws when anything writes it; writing
 * it writes the store.
 */
class PrefState<T>(
    private val key: String,
    private val read: () -> T,
    private val write: (T) -> Unit,
) : MutableState<T> {
    override var value: T
        get() {
            Defaults.version(key).intValue
            return read()
        }
        set(newValue) = write(newValue)

    override fun component1(): T = value
    override fun component2(): (T) -> Unit = { value = it }
}

fun stringPref(key: String, default: String) =
    PrefState(key, { Defaults.string(key) ?: default }, { Defaults.set(key, it) })

fun boolPref(key: String, default: Boolean) =
    PrefState(key, { Defaults.bool(key) ?: default }, { Defaults.set(key, it) })

fun intPref(key: String, default: Int) =
    PrefState(key, { Defaults.int(key) ?: default }, { Defaults.set(key, it) })

fun doublePref(key: String, default: Double) =
    PrefState(key, { Defaults.double(key) ?: default }, { Defaults.set(key, it) })

/** Reads a stored list of strings. */
fun JsonElement.stringListOrNull(): List<String>? =
    runCatching { jsonArray.map { it.jsonPrimitive.content } }.getOrNull()
