package io.github.mianxyz.fanqiecustomizer

import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method
import java.util.Collections
import java.util.HashSet

/**
 * Prevents top blank gaps in the bookmall staggered recommendation feed when scrolling back up.
 *
 * Host `staggeredinfinite.g` explicitly forces `GAP_HANDLING_NONE (0)` in both its constructor
 * and `onBind`, disabling `StaggeredGridLayoutManager.checkForGaps()`. When dynamic Compose cards
 * change height mid-scroll (observed 1102 -> 1160 px in live logs), each column accumulates a
 * different vertical offset; returning to position 0 stops when any column hits top and leaves
 * blank gaps above the remaining columns.
 */
internal class BookmallGapFix(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader
) {
    private val loggedClasses = Collections.synchronizedSet(HashSet<String>())

    fun install() {
        val managerClass = try {
            Class.forName(SGLM, false, loader)
        } catch (_: Throwable) {
            return
        }
        val setter: Method = try {
            managerClass.getDeclaredMethod("setGapStrategy", Int::class.javaPrimitiveType)
        } catch (_: Throwable) {
            return
        }
        module.hook(setter).intercept { chain ->
            val strategy = (chain.getArg(0) as? Number)?.toInt() ?: return@intercept chain.proceed()
            if (strategy != GAP_HANDLING_NONE || !host.on("enabled")) {
                return@intercept chain.proceed()
            }
            val caller = findBookmallCaller(Throwable().stackTrace)
            if (caller == null || !shouldEnableGapHandling(true, strategy, caller)) {
                return@intercept chain.proceed()
            }
            val selfName = chain.thisObject?.javaClass?.name ?: SGLM
            if (loggedClasses.add(selfName)) {
                host.log("Bookmall gap strategy: 0 -> 2 class=$selfName caller=$caller")
            }
            chain.proceed(arrayOf<Any>(GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS))
        }
    }

    companion object {
        private const val SGLM = "androidx.recyclerview.widget.StaggeredGridLayoutManager"
        private const val CALLER_PREFIX = "com.dragon.read.component.biz.impl.bookmall.holder.staggeredinfinite."
        internal const val GAP_HANDLING_NONE = 0
        internal const val GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS = 2

        @JvmStatic
        fun shouldEnableGapHandling(enabled: Boolean, strategy: Int, callerClass: String?): Boolean {
            return enabled && strategy == GAP_HANDLING_NONE &&
                callerClass != null && callerClass.startsWith(CALLER_PREFIX)
        }

        private fun findBookmallCaller(frames: Array<StackTraceElement>): String? {
            val limit = minOf(frames.size, 14)
            for (i in 0 until limit) {
                val cls = frames[i].className
                if (cls.startsWith(CALLER_PREFIX)) return cls
            }
            return null
        }
    }
}
