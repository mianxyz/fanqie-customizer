package io.github.mianxyz.fanqiecustomizer

object BookmallBusinessRules {
    @JvmStatic
    fun collapseChannels(actualVisibleCount: Int): Boolean = actualVisibleCount == 1
}
