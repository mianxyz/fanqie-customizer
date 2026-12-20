package io.github.mianxyz.fanqiecustomizer.ui.settings

import android.content.Context
import androidx.core.content.edit
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue

/**
 * 模块自身界面偏好（独立于 Rules.PREFS，不参与宿主同步，不影响番茄设置）。
 */
@Stable
class LocalPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 0 = 跟随系统, 1 = 浅色, 2 = 深色 */
    var themeMode by mutableIntStateOf(prefs.getInt(KEY_THEME_MODE, 0).coerceIn(0, 2))
        private set

    val recentQueries = mutableStateListOf<String>().apply {
        addAll(decodeList(prefs.getString(KEY_RECENT_QUERIES, "")))
    }

    val pinnedCategories = mutableStateListOf<String>().apply {
        addAll(decodeList(prefs.getString(KEY_PINNED_CATEGORIES, "")))
    }

    fun updateThemeMode(mode: Int) {
        val next = mode.coerceIn(0, 2)
        themeMode = next
        prefs.edit { putInt(KEY_THEME_MODE, next) }
    }

    fun recordQuery(raw: String) {
        val q = raw.replace(SEP, " ").replace('\n', ' ').replace('\r', ' ').trim()
        if (q.isEmpty()) return
        recentQueries.removeAll { it.equals(q, ignoreCase = true) }
        recentQueries.add(0, q.take(24))
        while (recentQueries.size > MAX_RECENT) recentQueries.removeAt(recentQueries.lastIndex)
        prefs.edit { putString(KEY_RECENT_QUERIES, encodeList(recentQueries)) }
    }

    fun clearQueries() {
        recentQueries.clear()
        prefs.edit { remove(KEY_RECENT_QUERIES) }
    }

    fun isPinned(categoryId: String): Boolean = categoryId in pinnedCategories

    fun togglePinned(categoryId: String): Boolean {
        val added = if (categoryId in pinnedCategories) {
            pinnedCategories.remove(categoryId)
            false
        } else {
            pinnedCategories.add(0, categoryId)
            true
        }
        prefs.edit { putString(KEY_PINNED_CATEGORIES, encodeList(pinnedCategories)) }
        return added
    }

    private fun encodeList(items: List<String>): String =
        items.filter { it.isNotBlank() }.joinToString(SEP)

    private fun decodeList(raw: String?): List<String> =
        raw.orEmpty().split(SEP).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    companion object {
        private const val PREFS_NAME = "pulp_ui"
        private const val KEY_THEME_MODE = "ui_theme_mode"
        private const val KEY_RECENT_QUERIES = "ui_recent_queries"
        private const val KEY_PINNED_CATEGORIES = "ui_pinned_categories"
        private const val SEP = "\u001F"
        private const val MAX_RECENT = 6

        fun themeModeLabel(mode: Int): String = when (mode) {
            1 -> "浅色"
            2 -> "深色"
            else -> "跟随系统"
        }
    }
}
