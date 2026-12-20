package io.github.mianxyz.fanqiecustomizer

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object BarInteractionRules {
    // A pale blue tint and a darker keyline keep the active item visible on a white shelf.
    @JvmStatic
    fun pillFill(dark: Boolean): Int = if (dark) 0x42FFFFFF else 0xB0CCD9EA.toInt()

    @JvmStatic
    fun pillStroke(dark: Boolean): Int = if (dark) 0x68FFFFFF else 0x53456587

    /** Slot coordinates for a centred bar. A floating bar can be narrower than the preview. */
    @JvmStatic
    fun dragPosition(x: Float, area: Float, bar: Float, count: Int): Float {
        if (count <= 1 || !bar.isFinite() || bar <= 0f || !area.isFinite() || !x.isFinite()) return 0f
        val slot = (x - (area - bar) / 2f) * count / bar - 0.5f
        return if (!slot.isFinite()) 0f else max(0f, min(count - 1f, slot))
    }

    /** A short deliberate swipe still advances one item on wide tablet tabs. */
    @JvmStatic
    fun releaseTab(position: Float, selected: Int, count: Int, distance: Float, threshold: Float): Int {
        if (count <= 1) return 0
        var target = if (position.isFinite()) position.roundToInt() else selected.coerceIn(0, count - 1)
        if (target == selected && distance.isFinite() && threshold.isFinite() && abs(distance) >= threshold) {
            target = if (distance > 0f) {
                if (target < count - 1) target + 1 else count - 1
            } else {
                if (target > 0) target - 1 else 0
            }
        }
        return max(0, min(count - 1, target))
    }

    @JvmStatic
    fun suspend(
        shown: Boolean,
        enabled: Boolean,
        alpha: Float,
        intersectsScreen: Boolean,
        operationOverlay: Boolean
    ): Boolean = !shown || !enabled || alpha <= 0.05f || !intersectsScreen || operationOverlay
}
