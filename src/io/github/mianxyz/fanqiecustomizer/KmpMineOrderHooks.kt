package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap

/**
 * KMP Compose "Mine" quick-access order/mall slot filter (CN 7.4.7.32 / 7.4.9.32 / 7.5.1.17).
 */
class KmpMineOrderHooks internal constructor(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader?,
    private val appContext: Context?
) {
    private class StateMeta(val labelField: Field, val visibleField: Field, val copyMethod: Method?)

    private val stateMetaCache: MutableMap<Class<*>, StateMeta> =
        Collections.synchronizedMap(WeakHashMap())

    fun install() {
        try {
            val itemType = Class.forName(AD_ORDER_ITEM, false, loader)
            val refresh = findRefreshMethod(itemType)
            if (refresh == null) {
                host.log("KmpMineOrderHooks skipped: AdOrderItem#n()V not found")
                return
            }
            val stateField = itemType.getDeclaredField("c").apply { isAccessible = true }
            val stateInterface = HostSymbols.type("androidx.compose.runtime.State", loader)
            val mutableInterface = HostSymbols.type("androidx.compose.runtime.MutableState", loader)
            val getValue = stateInterface.getMethod(HostSymbols.publicMethodName(stateInterface, "getValue"))
            val setValue = mutableInterface.getMethod(
                HostSymbols.publicMethodName(mutableInterface, "setValue", Any::class.java),
                Any::class.java
            )
            module.hook(refresh).intercept { chain ->
                val result = chain.proceed()
                try {
                    applyVisibility(chain.thisObject, stateField, getValue, setValue)
                } catch (error: Throwable) {
                    host.log("KmpMineOrderHooks update failed: ${PrivacyRules.errorType(error)}")
                }
                result
            }
            host.log("KmpMineOrderHooks registered: $AD_ORDER_ITEM#${refresh.name}()V")
        } catch (_: ClassNotFoundException) {
            // Older non-KMP hosts do not contain AdOrderItem.
        } catch (error: Throwable) {
            host.log("KmpMineOrderHooks skipped: ${PrivacyRules.errorType(error)}")
        }
    }

    @Throws(Throwable::class)
    private fun applyVisibility(item: Any?, stateField: Field, getValue: Method, setValue: Method) {
        if (item == null) return
        val mutableState = stateField.get(item) ?: return
        val state = getValue.invoke(mutableState) ?: return
        val stateClass = state.javaClass
        var meta = stateMetaCache[stateClass]
        if (meta == null) {
            val labelField = stateClass.getDeclaredField("c").apply { isAccessible = true }
            val visibleField = stateClass.getDeclaredField("h").apply { isAccessible = true }
            meta = StateMeta(labelField, visibleField, findCopyMethod(stateClass))
            stateMetaCache[stateClass] = meta
        }
        val label = meta.labelField.get(state) as? String ?: return
        if (meta.visibleField.type != Boolean::class.javaPrimitiveType) return
        val currentVisible = meta.visibleField.getBoolean(state)
        val enabled = host.on("enabled")
        val show = !enabled || shouldShow(label, host.on("mine_shop"), host.on("mine_order"))
        if (currentVisible == show) return
        val copy = meta.copyMethod ?: return
        val updated = copy.invoke(
            null, state, null, null, null, null, null, null, null, show, null, COPY_KEEP_ALL_EXCEPT_VISIBLE
        )
        if (updated != null) {
            setValue.invoke(mutableState, updated)
            if (!show) {
                val key = targetKey(label)
                if (key != null && appContext != null) ControlCatalog.reportHit(appContext, key)
                host.log("KmpMineOrderHooks hidden: $key label=$label")
            } else {
                host.log("KmpMineOrderHooks restored: label=$label")
            }
        }
    }

    companion object {
        private const val AD_ORDER_ITEM = "com.dragon.read.kmp.mine.tab.quickaccess.item.order.AdOrderItem"
        private const val COPY_KEEP_ALL_EXCEPT_VISIBLE = 0x37f // clears bit 7 (field h)

        @JvmStatic
        fun shouldShow(label: String?, hideShop: Boolean, hideOrder: Boolean): Boolean = when (targetKey(label)) {
            "mine_shop" -> !hideShop
            "mine_order" -> !hideOrder
            else -> true
        }

        @JvmStatic
        fun targetKey(label: String?): String? {
            if (label == null) return null
            return when (label.replace('\u00a0', ' ').trim()) {
                "商城" -> "mine_shop"
                "我的订单" -> "mine_order"
                else -> null
            }
        }

        private fun findRefreshMethod(itemType: Class<*>): Method? = try {
            val m = itemType.getDeclaredMethod("n")
            if (!Modifier.isStatic(m.modifiers) && m.returnType == Void.TYPE) m else null
        } catch (_: NoSuchMethodException) {
            null
        }

        @JvmStatic
        fun findCopyMethod(stateClass: Class<*>): Method? {
            var match: Method? = null
            for (m in stateClass.declaredMethods) {
                if (!Modifier.isStatic(m.modifiers) || m.returnType != stateClass) continue
                val params = m.parameterTypes
                if (params.size != 11) continue
                if (params[0] != stateClass || params[3] != String::class.java || params[5] != String::class.java ||
                    params[6] != String::class.java || params[8] != Boolean::class.javaPrimitiveType ||
                    params[9] != String::class.java || params[10] != Int::class.javaPrimitiveType
                ) continue
                if (match != null && match.name != m.name) return null
                match = m
            }
            match?.isAccessible = true
            return match
        }
    }
}
