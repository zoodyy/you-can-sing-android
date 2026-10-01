package net.youcansing.learn2sing.i18n

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.Defaults
import java.util.Locale

/**
 * A language the app can be displayed in. The code matches the iOS app's localizations,
 * and the strings come from the same catalogue (see tools/convert_strings.py).
 */
enum class AppLanguage(val code: String, val nativeName: String, val englishName: String) {
    English("en", "English", "English"),
    German("de", "Deutsch", "German"),
    Spanish("es", "Español", "Spanish"),
    French("fr", "Français", "French"),
    Italian("it", "Italiano", "Italian"),
    Portuguese("pt-BR", "Português (Brasil)", "Portuguese (Brazil)"),
    Dutch("nl", "Nederlands", "Dutch"),
    Russian("ru", "Русский", "Russian"),
    Polish("pl", "Polski", "Polish"),
    Turkish("tr", "Türkçe", "Turkish"),
    Swedish("sv", "Svenska", "Swedish"),
    Japanese("ja", "日本語", "Japanese"),
    Korean("ko", "한국어", "Korean"),
    Chinese("zh-Hans", "简体中文", "Chinese (Simplified)"),
    Arabic("ar", "العربية", "Arabic");

    /** Drives number and date formatting in the app's language, not the device's. */
    val locale: Locale get() = Locale.forLanguageTag(code)

    /** Mirrored for a script read from right to left. */
    val layoutDirection: LayoutDirection
        get() = if (this == Arabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    companion object {
        fun from(code: String?): AppLanguage? = entries.firstOrNull { it.code == code }
    }
}

/**
 * Holds the selected language. Chosen in Settings ▸ Language rather than following the
 * device, so it lives in the app's own store and only there: it is deliberately absent
 * from the profile the backup uploads, so a reinstall comes back up in English.
 */
object LanguageManager {
    const val storageKey = "appLanguage"

    private lateinit var context: Context
    private val tables = HashMap<AppLanguage, Map<String, String>>()

    /** Observed by every screen through `L`, so picking a language repaints the app. */
    var language by mutableStateOf(AppLanguage.English)
        private set

    fun init(context: Context) {
        this.context = context.applicationContext
        language = AppLanguage.from(Defaults.string(storageKey)) ?: AppLanguage.English
    }

    fun select(language: AppLanguage) {
        if (language == this.language) return
        this.language = language
        Defaults.set(storageKey, language.code)
    }

    /** The translations for `language`, read from its asset once. */
    fun table(language: AppLanguage): Map<String, String> {
        if (language == AppLanguage.English) return emptyMap()
        synchronized(tables) {
            tables[language]?.let { return it }
            val loaded = runCatching {
                val text = context.assets.open("i18n/${language.code}.json").bufferedReader().use { it.readText() }
                (AppJson.parseToJsonElement(text) as JsonObject).mapValues { it.value.jsonPrimitive.content }
            }.getOrDefault(emptyMap())
            tables[language] = loaded
            return loaded
        }
    }
}

/**
 * Looks `key` — the English text — up in the selected language, falling back to the
 * English itself. Read inside a composable it subscribes to the language, so a change
 * of language redraws whatever called it.
 */
fun L(key: String): String {
    val language = LanguageManager.language
    if (language == AppLanguage.English) return key
    return LanguageManager.table(language)[key] ?: key
}

/** `L` with format arguments, for messages that interpolate (`%s`, `%d`, `%1$d`). */
fun L(key: String, vararg arguments: Any?): String {
    val pattern = L(key)
    return runCatching { String.format(LanguageManager.language.locale, pattern, *arguments) }
        .getOrDefault(pattern)
}
