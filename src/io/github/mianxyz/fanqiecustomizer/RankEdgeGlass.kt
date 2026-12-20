package io.github.mianxyz.fanqiecustomizer

import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Rank-local edge ownership, independent from the optional panel background. */
class RankEdgeGlass private constructor(v: View) :
    View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    private val root = WeakReference(v)
    private val edgeViews = WeakHashMap<View, Boolean>()
    private val backgrounds = WeakHashMap<View, Drawable>()
    private val foregrounds = WeakHashMap<View, Drawable>()
    private val fades = WeakHashMap<View, Boolean>()
    private val lengths = WeakHashMap<View, Int>()
    private var feather = false
    private var featherPx = -1

    private fun id(v: View): String {
        val id = v.id
        if (id == View.NO_ID || id == 0) return ""
        val res = v.resources
        val cache = synchronized(idCache) {
            idCache.getOrPut(res) { HashMap() }
        }
        synchronized(cache) {
            if (cache.containsKey(id)) return cache[id] ?: ""
        }
        val entry = try {
            HostSymbols.canonicalResource(res.getResourceEntryName(id))
        } catch (_: Throwable) {
            ""
        }
        synchronized(cache) {
            if (cache.size < 4096) cache[id] = entry
        }
        return entry
    }

    private fun fadeMask(d: Drawable?): Boolean =
        d is GradientDrawable && neutralFade(d.colors)

    private fun discover(v: View) {
        val entry = id(v)
        if (NativeCoverGlass.rankEdge(entry)) {
            edgeViews[v] = true
            if (fadeMask(v.background)) backgrounds[v] = v.background
            if (fadeMask(v.foreground)) foregrounds[v] = v.foreground
        }
        if (entry == "hlf" || entry == "gi1") {
            fades[v] = v.isHorizontalFadingEdgeEnabled
            lengths[v] = v.horizontalFadingEdgeLength
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) discover(v.getChildAt(i))
        }
    }

    private fun apply() {
        for (v in edgeViews.keys) {
            if (fadeMask(v.background)) {
                backgrounds[v] = v.background
                v.background = null
            }
            if (fadeMask(v.foreground)) {
                foregrounds[v] = v.foreground
                v.foreground = null
            }
        }
        for (v in fades.keys) {
            if (v.isHorizontalFadingEdgeEnabled != feather) v.isHorizontalFadingEdgeEnabled = feather
            val length = if (feather) {
                if (featherPx < 0) featherPx = max(1, (10f * v.resources.displayMetrics.density).roundToInt())
                featherPx
            } else {
                lengths[v] ?: 0
            }
            if (v.horizontalFadingEdgeLength != length) v.setFadingEdgeLength(length)
        }
    }

    override fun onPreDraw(): Boolean {
        apply()
        return true
    }

    override fun onViewAttachedToWindow(v: View) {
        v.viewTreeObserver.removeOnPreDrawListener(this)
        v.viewTreeObserver.addOnPreDrawListener(this)
        apply()
    }

    override fun onViewDetachedFromWindow(v: View) {
        if (v.viewTreeObserver.isAlive) v.viewTreeObserver.removeOnPreDrawListener(this)
    }

    companion object {
        private val states = WeakHashMap<View, RankEdgeGlass>()
        private val idCache = WeakHashMap<Resources, MutableMap<Int, String>>()

        @JvmStatic
        fun neutralFade(colors: IntArray?): Boolean {
            if (colors == null || colors.size < 2) return false
            var opaque = false
            var transparent = false
            for (c in colors) {
                val a = c ushr 24
                val r = (c ushr 16) and 255
                val g = (c ushr 8) and 255
                val b = c and 255
                if (max(r, max(g, b)) - min(r, min(g, b)) > 16) return false
                opaque = opaque || a > 200
                transparent = transparent || a < 96
            }
            return opaque && transparent
        }

        @JvmStatic
        fun update(panel: View, enabled: Boolean, feather: Boolean) {
            if (!enabled) {
                restore(panel)
                return
            }
            var state = states[panel]
            if (state == null) {
                state = RankEdgeGlass(panel)
                states[panel] = state
                panel.addOnAttachStateChangeListener(state)
                panel.viewTreeObserver.addOnPreDrawListener(state)
                state.discover(panel)
            }
            state.feather = feather
            state.apply()
        }

        @JvmStatic
        fun restore(panel: View) {
            val s = states.remove(panel) ?: return
            panel.removeOnAttachStateChangeListener(s)
            if (panel.viewTreeObserver.isAlive) panel.viewTreeObserver.removeOnPreDrawListener(s)
            for ((v, bg) in s.backgrounds) if (v.background == null) v.background = bg
            for ((v, fg) in s.foregrounds) if (v.foreground == null) v.foreground = fg
            for ((v, fade) in s.fades) {
                v.isHorizontalFadingEdgeEnabled = fade
                v.setFadingEdgeLength(s.lengths[v] ?: 0)
            }
        }

        @JvmStatic
        fun restoreRoot(root: View?) {
            for (v in ArrayList(states.keys)) {
                if (root == null || v.rootView === root) restore(v)
            }
        }
    }
}
