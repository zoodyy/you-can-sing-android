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

    /** `nativeName` and `englishName` as they read inside a parenthesis of their own,
     *  on the Language screen's Automatic row: never "Automático (Português (Brasil))". */
    val nativeNameInline: String get() = if (this == Portuguese) "Português do Brasil" else nativeName

    val englishNameInline: String
        get() = when (this) {
            Portuguese -> "Brazilian Portuguese"
            Chinese -> "Simplified Chinese"
            else -> englishName
        }

    /** Drives number and date formatting in the app's language, not the device's. */
    val locale: Locale get() = Locale.forLanguageTag(code)

    /** Mirrored for a script read from right to left. */
    val layoutDirection: LayoutDirection
        get() = if (this == Arabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    companion object {
        fun from(code: String?): AppLanguage? = entries.firstOrNull { it.code == code }

        /**
         * The language Automatic shows the app in: the one the device is set to, when
         * the app has it, and English when it doesn't. Only the device's first language
         * counts. Matched the way iOS picks an app's localization: Portuguese (Portugal)
         * gets Portuguese (Brazil), Spanish (Mexico) gets Spanish, and Traditional
         * Chinese gets English rather than the Simplified script.
         */
        val device: AppLanguage
            get() {
                val locale = android.content.res.Resources.getSystem().configuration.locales[0] ?: return English
                return when (val language = locale.language) {
                    "pt" -> Portuguese
                    "zh" -> {
                        val script = locale.script
                        val traditional = script == "Hant" || (script.isEmpty() && locale.country in setOf("TW", "HK", "MO"))
                        if (traditional) English else Chinese
                    }
                    else -> entries.firstOrNull { it.code == language } ?: English
                }
            }
    }
}

/** The row checked in Settings ▸ Language: one of the app's languages, or Automatic,
 *  which stands for whichever of them the device's language is. */
sealed class LanguageChoice {
    data object Automatic : LanguageChoice()
    data class Specific(val language: AppLanguage) : LanguageChoice()

    /** How the profile document records the choice: "automatic", or the language's code. */
    val profileValue: String
        get() = when (this) {
            Automatic -> "automatic"
            is Specific -> language.code
        }
}

/**
 * Holds the chosen language and the one the app is displayed in. Chosen in Settings ▸
 * Language: "Automatic", the default, follows the device's language (English where the
 * app doesn't have it), and every other row fixes one language. The choice lives in the
 * app's own store alone: the profile reports it (`selectedLanguage`) but nothing ever
 * reads that back, so a reinstall comes back up on Automatic.
 */
object LanguageManager {
    /** Holds the code of a language picked on the Language screen; Automatic is the
     *  key's absence, so a new install follows the device. */
    const val storageKey = "appLanguage"

    private lateinit var context: Context
    private val tables = HashMap<AppLanguage, Map<String, String>>()

    /** The row checked on the Language screen: the only thing anything sets. */
    var choice by mutableStateOf<LanguageChoice>(LanguageChoice.Automatic)
        private set

    /** The language the app is displayed in: the chosen one, or the device's for
     *  Automatic. Observed by every screen through `L`, so a change repaints the app. */
    var language by mutableStateOf(AppLanguage.English)
        private set

    /** What Automatic stands for, shown beside it on the Language screen. */
    var deviceLanguage by mutableStateOf(AppLanguage.English)
        private set

    fun init(context: Context) {
        this.context = context.applicationContext
        // Unset means Automatic, and so does a code the app has no language for.
        val stored = AppLanguage.from(Defaults.string(storageKey))
        deviceLanguage = AppLanguage.device
        choice = stored?.let { LanguageChoice.Specific(it) } ?: LanguageChoice.Automatic
        language = stored ?: deviceLanguage
    }

    fun choose(choice: LanguageChoice) {
        if (choice == this.choice) return
        this.choice = choice
        when (choice) {
            LanguageChoice.Automatic -> Defaults.remove(storageKey)
            is LanguageChoice.Specific -> Defaults.set(storageKey, choice.language.code)
        }
        resolve()
    }

    /** The device's language may have changed (the system announced a new locale). */
    fun refreshDeviceLanguage() {
        val device = AppLanguage.device
        if (device == deviceLanguage) return
        deviceLanguage = device
        resolve()
    }

    private fun resolve() {
        val resolved = when (val c = choice) {
            LanguageChoice.Automatic -> deviceLanguage
            is LanguageChoice.Specific -> c.language
        }
        if (resolved != language) language = resolved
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
