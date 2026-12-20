package io.github.mianxyz.fanqiecustomizer

import kotlin.math.abs
import kotlin.math.max

/** Preserve native tab identities and indices; calculate only a visibility mask. */
object BottomNavigationRules {
    const val BAR: String = "com.dragon.read.widget.BottomTabBarLayout"

    @JvmStatic
    fun visibleSlot(
        main: Boolean,
        overlay: Boolean,
        visibility: Int,
        width: Int,
        hidden: Boolean,
        measured: Boolean
    ): Boolean = main && !overlay && visibility == 0 && (!measured || width > 0) && !hidden

    @JvmStatic
    fun nearest(x: Float, indices: IntArray, centers: FloatArray): Int {
        var best = -1
        var distance = Float.MAX_VALUE
        for (n in indices.indices) {
            val d = abs(x - centers[n])
            if (d.isFinite() && d < distance) {
                distance = d
                best = indices[n]
            }
        }
        return best
    }

    @JvmStatic
    fun slotEdge(width: Int, ordinal: Int, count: Int): Int =
        if (count <= 0) 0 else (max(0, width).toLong() * ordinal / count).toInt()

    @JvmStatic
    fun dockedPadding(top: Int, bottom: Int, systemInset: Int): IntArray =
        intArrayOf(0, top, 0, bottom + max(0, systemInset))

    @JvmStatic
    fun hidden(enabled: Boolean, types: List<String>?, keys: Set<String>?): BooleanArray {
        if (types == null) return BooleanArray(0)
        val hidden = BooleanArray(types.size)
        var visible = false
        for (i in hidden.indices) {
            val key = Rules.tabKey(types[i])
            hidden[i] = enabled && key != null && keys != null && keys.contains(key)
            visible = visible || !hidden[i]
        }
        if (!visible && hidden.isNotEmpty()) hidden[0] = false
        return hidden
    }

    @JvmStatic
    fun animation(enabled: Boolean, keys: Set<String>?, original: Boolean): Boolean {
        if (enabled && keys != null) {
            for (key in Rules.TAB_KEYS) if (keys.contains(key)) return false
        }
        return original
    }
}
