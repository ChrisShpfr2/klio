package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Klio's languages (Settings → Look → Language). Their names stay in their own language. */
enum class KlioLanguage(val code: String, override val label: String) : Choice { ENGLISH("en", "English"), GERMAN("de", "Deutsch") }

/**
 * Klio in another language. Klio's screens write English; [tr] (used by every [T]) swaps it for the chosen language
 * from assets/klio_<code>.txt ("English<TAB>translation" per line; {0}, {1}… stand for parts that change, such as
 * numbers or names). Video titles and SmartTube's own dialogs stay as they are.
 */
object KlioLang {
    private const val PREFS = "lumen_prefs"
    var language by mutableStateOf(KlioLanguage.ENGLISH)
        private set
    private var exact: Map<String, String> = emptyMap()
    private var patterns: List<Pair<Regex, String>> = emptyList()
    private var app: Context? = null

    @JvmStatic
    fun init(c: Context) {
        app = c.applicationContext
        val code = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("klio_lang", "en")
        language = KlioLanguage.values().firstOrNull { it.code == code } ?: KlioLanguage.ENGLISH
        load(c)
    }

    fun set(c: Context, l: KlioLanguage) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("klio_lang", l.code).apply()
        language = l
        load(c)
        // SmartTube's own language setting is left alone on purpose: it also sets the language YouTube answers in, and
        // YouTube then sends machine-translated video titles instead of the originals.
    }

    private fun load(c: Context) {
        if (language == KlioLanguage.ENGLISH) { exact = emptyMap(); patterns = emptyList(); return }
        val e = HashMap<String, String>()
        val p = ArrayList<Pair<Regex, String>>()
        runCatching {
            c.assets.open("klio_${language.code}.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    if (line.isBlank() || line.startsWith("#")) return@forEach
                    val tab = line.indexOf('\t'); if (tab <= 0) return@forEach
                    val en = line.substring(0, tab).replace("\\n", "\n")
                    val tr = line.substring(tab + 1).replace("\\n", "\n")
                    if (en.contains("{0}")) {
                        // "{0} of {1} videos" → ^(.+?) of (.+?) videos$
                        val re = Regex("\\{(\\d)\\}").split(en).joinToString("(.+?)") { Regex.escape(it) }
                        p += Regex("^$re$", RegexOption.DOT_MATCHES_ALL) to tr
                    } else e[en] = tr
                }
            }
        }.onFailure { android.util.Log.w("KlioLang", "no ${language.code} texts", it) }
        exact = e
        // The most specific first (most fixed text).
        patterns = p.sortedByDescending { it.first.pattern.replace("(.+?)", "").length }
    }

    /** [s] in Klio's language (as it is when there's no translation). */
    fun tr(s: String): String {
        if (language == KlioLanguage.ENGLISH || s.isEmpty()) return s
        exact[s]?.let { return it }
        for ((re, out) in patterns) {
            val m = re.matchEntire(s) ?: continue
            // The order of {n} in the translation may differ from the English.
            return Regex("\\{(\\d)\\}").replace(out) { g -> m.groupValues.getOrNull(g.groupValues[1].toInt() + 1).orEmpty() }
        }
        return s
    }
}
