package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import android.content.res.Configuration
import android.view.View
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * Resolve Fanqie's own day/night skin before falling back to Android system uiMode.
 *
 * When a phone enables system dark mode while Fanqie stays in light mode (white page,
 * black text), reading `configuration.uiMode` alone paints dark glass behind black text.
 */
object HostTheme {
    private const val SKIN_MANAGER = "com.dragon.read.base.skin.SkinManager"
    private val MISSING: Method = Any::class.java.getDeclaredMethod("hashCode")
    private val cache = WeakHashMap<ClassLoader, Method>()
    @Volatile private var hostLoader: ClassLoader? = null

    @JvmStatic
    fun init(loader: ClassLoader?) {
        hostLoader = loader
    }

    @JvmStatic
    fun resolve(hostNight: Boolean?, uiModeNight: Boolean): Boolean =
        hostNight ?: uiModeNight

    @JvmStatic
    fun hostNightOrNull(context: Context?): Boolean? {
        val loader = hostLoader ?: context?.classLoader ?: return null
        val method = resolveMethod(loader) ?: return null
        return try {
            method.invoke(null) as? Boolean
        } catch (_: Throwable) {
            null
        }
    }

    @JvmStatic
    fun isNight(view: View?): Boolean = isNight(view?.context)

    @JvmStatic
    fun isNight(context: Context?): Boolean {
        val uiNight = context != null &&
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return resolve(hostNightOrNull(context), uiNight)
    }

    private fun resolveMethod(loader: ClassLoader): Method? {
        synchronized(cache) {
            val cached = cache[loader]
            if (cached != null) return if (cached === MISSING) null else cached
        }
        val found = try {
            val cls = HostSymbols.type(SKIN_MANAGER, loader)
            val name = HostSymbols.publicMethodName(cls, "isNightMode")
            val m = cls.getMethod(name)
            if (m.returnType == Boolean::class.javaPrimitiveType &&
                java.lang.reflect.Modifier.isStatic(m.modifiers)
            ) m else null
        } catch (_: Throwable) {
            null
        }
        synchronized(cache) {
            cache[loader] = found ?: MISSING
        }
        return found
    }
}
