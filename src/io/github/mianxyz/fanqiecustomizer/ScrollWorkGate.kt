package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import io.github.libxposed.api.XposedModule
import java.util.WeakHashMap

/** UI-thread-only coordination; never changes the host touch result or listeners. */
object ScrollWorkGate {
    private class State {
        var touching = false
        var lastScroll = 0L
        var scrollListener: ViewTreeObserver.OnScrollChangedListener? = null
        var attachRegistered = false
    }

    private val states = WeakHashMap<View, State>()
    private var installed = false
    private var recyclerInstalled = false
    private val scrolling = WeakHashMap<View, Int>()

    @JvmStatic
    fun observeRecycler(module: XposedModule, loader: ClassLoader?) {
        if (recyclerInstalled) return
        try {
            val cls = Class.forName("androidx.recyclerview.widget.RecyclerView", false, loader)
            module.hook(cls.getDeclaredMethod("setScrollState", Int::class.javaPrimitiveType!!)).intercept { chain ->
                val view = chain.thisObject as View
                val next = chain.getArg(0) as Int
                if (next == 0) scrolling.remove(view) else scrolling[view] = next
                state(view.rootView).lastScroll = SystemClock.uptimeMillis()
                chain.proceed()
            }
            recyclerInstalled = true
        } catch (error: Throwable) {
            AsyncLog.log(module, Log.INFO, "FanqieCustomizer", "Recycler scroll observation failed: ${error.javaClass.simpleName}")
        }
    }

    @JvmStatic
    fun install(module: XposedModule) {
        if (installed) return
        try {
            module.hook(Activity::class.java.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)).intercept { chain ->
                val a = chain.thisObject as Activity
                val root = a.window?.decorView ?: return@intercept chain.proceed()
                val state = state(root)
                val action = (chain.getArg(0) as MotionEvent).actionMasked
                if (action == MotionEvent.ACTION_DOWN) state.touching = true
                try {
                    chain.proceed()
                } finally {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        state.touching = false
                        state.lastScroll = SystemClock.uptimeMillis()
                    }
                }
            }
            installed = true
        } catch (error: Throwable) {
            AsyncLog.log(module, Log.INFO, "FanqieCustomizer", "Scroll observation failed: ${error.javaClass.simpleName}")
        }
    }

    private fun attachScrollListener(root: View, tracked: State) {
        if (tracked.scrollListener != null || !root.isAttachedToWindow) return
        val listener = ViewTreeObserver.OnScrollChangedListener { tracked.lastScroll = SystemClock.uptimeMillis() }
        tracked.scrollListener = listener
        root.viewTreeObserver.addOnScrollChangedListener(listener)
    }

    private fun state(root: View): State {
        var s = states[root]
        if (s == null) {
            s = State()
            states[root] = s
        }
        val tracked = s
        if (root.isAttachedToWindow) {
            attachScrollListener(root, tracked)
        }
        if (!tracked.attachRegistered) {
            tracked.attachRegistered = true
            root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    attachScrollListener(v, tracked)
                }

                override fun onViewDetachedFromWindow(v: View) {
                    val listener = tracked.scrollListener ?: return
                    tracked.scrollListener = null
                    if (v.viewTreeObserver.isAlive) v.viewTreeObserver.removeOnScrollChangedListener(listener)
                }
            })
        }
        return tracked
    }

    @JvmStatic
    fun busy(view: View?): Boolean {
        if (view == null) return false
        val root = view.rootView
        val s = state(root)
        if (s.touching || SystemClock.uptimeMillis() - s.lastScroll < 180) return true
        if (scrolling.isEmpty()) return false
        for ((key, value) in scrolling) {
            if (value != 0 && key.isAttachedToWindow && key.isShown && key.rootView === root) return true
        }
        return false
    }
}
