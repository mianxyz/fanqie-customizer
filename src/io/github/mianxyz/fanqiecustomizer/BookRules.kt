package io.github.mianxyz.fanqiecustomizer

import kotlin.math.abs

/** Pure rules shared by native search, the ID dialog and reader badges. */
object BookRules {
    @JvmStatic
    fun bookId(text: String?): String? {
        if (text == null) return null
        val value = text.trim()
        if (value.isEmpty() || value.length > 24) return null
        var nonzero = false
        for (c in value) {
            if (c < '0' || c > '9') return null
            nonzero = nonzero || c != '0'
        }
        return if (nonzero) value else null
    }

    @JvmStatic
    fun searchId(text: String?): String? {
        val id = bookId(text)
        return if (id != null && id.length >= 16) id else null
    }

    @JvmStatic
    fun needsUnfold(shown: Boolean, enabled: Boolean, rotation: Float, text: String?): Boolean =
        shown && enabled && abs(rotation) < 0.5f && "展开全部" == text?.trim()

    @JvmStatic
    fun isSettingsPage(name: String?): Boolean =
        name == "com.dragon.read.component.biz.impl.mine.settings.SettingsActivity" ||
            name == "com.dragon.read.component.biz.impl.mine.settings.KmpSettingsActivity" ||
            name == "com.dragon.read.component.biz.impl.mine.settings.KmpRootSettingsActivity"

    @JvmStatic
    fun isBookPage(name: String?): Boolean =
        name == "com.dragon.read.reader.detail.BookDetailActivity" || isReaderPage(name)

    @JvmStatic
    fun isReaderPage(name: String?): Boolean =
        name == "com.dragon.read.reader.ui.ReaderActivity"
}
