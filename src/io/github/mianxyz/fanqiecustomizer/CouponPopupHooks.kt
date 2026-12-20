package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Intercept coupon popups routed through CyberStudio/Silk-Road receivers and
 * unmapped 6-arg PopProxy entry points without altering SHA-locked UpdatePopupHooks.java.
 *
 * Matches strictly by host popup enum constants or exact queue IDs; never matches visible text.
 */
internal class CouponPopupHooks(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader,
    private val logAlways: (String) -> Unit
) {
    private val hookedReceivers: MutableSet<Class<*>> = ConcurrentHashMap.newKeySet()
    private val seenPassthrough: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val idMethods = ConcurrentHashMap<Class<*>, Method>()
    private val interceptMethods = ConcurrentHashMap<Class<*>, Method>()
    private val failMethods = ConcurrentHashMap<Class<*>, Method>()
    private val suppressedLogs = AtomicInteger(0)

    @Volatile private var propertiesClass: Class<*>? = null
    @Volatile private var propertyIdMethod: Method? = null
    @Volatile private var listenerClass: Class<*>? = null
    @Volatile private var listenerInterceptMethod: Method? = null

    fun install() {
        if (!host.on("enabled") || !host.on(UpdatePopupRules.COUPON)) {
            logAlways("CouponPopup hooks skipped (hide_coupon_popup=false)")
            return
        }
        resolveContracts()
        var enqueue6 = 0
        var popup6 = 0
        var inject = 0
        val popProxy = try {
            Class.forName(POP_PROXY, false, loader)
        } catch (error: Throwable) {
            logAlways("CouponPopup PopProxy unavailable: ${PrivacyRules.errorType(error)}")
            null
        }
        if (popProxy != null) {
            enqueue6 = hookQueueMethod(popProxy, "enqueue\$utils_release")
            popup6 = hookQueueMethod(popProxy, "popup")
            inject = hookInjectReceiver(popProxy)
        }
        val direct = try {
            val couponReceiver = Class.forName(COUPON_RECEIVER, false, loader)
            if (hookReceiverClass(couponReceiver)) 1 else 0
        } catch (_: ClassNotFoundException) {
            0
        } catch (error: Throwable) {
            logAlways("CouponPopup direct receiver unavailable: ${PrivacyRules.errorType(error)}")
            0
        }
        logAlways("CouponPopup hooks: active=true enqueue6=$enqueue6 popup6=$popup6 inject=$inject direct=$direct")
    }

    private fun resolveContracts() {
        try {
            val props = Class.forName(PROPERTIES, false, loader)
            propertiesClass = props
            val getter = props.getMethod("getID")
            if (getter.returnType == String::class.java && !Modifier.isStatic(getter.modifiers)) {
                propertyIdMethod = getter
            }
        } catch (_: Throwable) {
            // Fall back to per-class getID() lookup.
        }
        try {
            val listener = Class.forName(LISTENER, false, loader)
            listenerClass = listener
            val method = listener.getMethod("intercept")
            if (!Modifier.isStatic(method.modifiers)) {
                listenerInterceptMethod = method
            }
        } catch (_: Throwable) {
            // Fall back to per-class intercept() lookup.
        }
    }

    private fun hookQueueMethod(popProxy: Class<*>, methodName: String): Int {
        var count = 0
        for (method in popProxy.declaredMethods) {
            if (method.name != methodName || Modifier.isStatic(method.modifiers)) continue
            if (method.returnType != Void.TYPE) continue
            val params = method.parameterTypes
            if (params.size != 6) continue
            if (params[0] != Activity::class.java || params[4] != String::class.java || params[5] != Boolean::class.javaPrimitiveType) continue
            val propsType = propertiesClass
            if (propsType != null && params[1] != propsType) continue
            val lType = listenerClass
            if (lType != null && params[3] != lType) continue
            try {
                module.hook(method).intercept { chain ->
                    if (!host.on("enabled") || !host.on(UpdatePopupRules.COUPON)) return@intercept chain.proceed()
                    val matchedId = try {
                        matchCouponProperty(chain.getArg(1))
                    } catch (error: Throwable) {
                        logCapped("CouponPopup property check failed: ${PrivacyRules.errorType(error)}")
                        null
                    }
                    if (matchedId != null) {
                        notifyIntercept(chain.getArg(3))
                        logCapped("CouponPopup suppressed ($methodName): $matchedId")
                        host.log("PopProxy coupon suppressed: $matchedId")
                        return@intercept null
                    }
                    chain.proceed()
                }
                count++
            } catch (error: Throwable) {
                logAlways("CouponPopup hook failed $methodName: ${PrivacyRules.errorType(error)}")
            }
        }
        return count
    }

    private fun hookInjectReceiver(popProxy: Class<*>): Int {
        var count = 0
        for (method in popProxy.declaredMethods) {
            if (method.name != "injectPopReceiver" || Modifier.isStatic(method.modifiers)) continue
            val params = method.parameterTypes
            if (params.size != 2 || params[0] != String::class.java) continue
            try {
                module.hook(method).intercept { chain ->
                    try {
                        val id = chain.getArg(0) as? String
                        val receiver = chain.getArg(1)
                        if (receiver != null && UpdatePopupRules.queueSetting(id) == UpdatePopupRules.COUPON) {
                            hookReceiverClass(receiver.javaClass)
                        }
                    } catch (error: Throwable) {
                        logCapped("CouponPopup inject inspect failed: ${PrivacyRules.errorType(error)}")
                    }
                    chain.proceed()
                }
                count++
            } catch (error: Throwable) {
                logAlways("CouponPopup hook failed injectPopReceiver: ${PrivacyRules.errorType(error)}")
            }
        }
        return count
    }

    private fun hookReceiverClass(cls: Class<*>): Boolean {
        if (!hookedReceivers.add(cls)) return false
        val target = findReceiverDispatchMethod(cls) ?: return false
        return try {
            module.hook(target).intercept { chain ->
                val id = chain.getArg(0) as? String
                if (host.on("enabled") && host.on(UpdatePopupRules.COUPON) &&
                    UpdatePopupRules.queueSetting(id) == UpdatePopupRules.COUPON
                ) {
                    notifyFailed(chain.getArg(2))
                    logCapped("CouponPopup suppressed (receiver): $id")
                    host.log("PopProxy coupon receiver suppressed: $id")
                    return@intercept null
                }
                if (cls.name == COUPON_RECEIVER && id != null &&
                    seenPassthrough.size < 32 && seenPassthrough.add(id)
                ) {
                    logAlways("CouponPopup passthrough id=$id")
                }
                chain.proceed()
            }
            true
        } catch (error: Throwable) {
            logAlways("CouponPopup receiver hook failed ${cls.name}: ${PrivacyRules.errorType(error)}")
            false
        }
    }

    private fun matchCouponProperty(properties: Any?): String? {
        if (properties == null) return null
        if (properties is Enum<*>) {
            val enumName = properties.name
            val enumClass = HostSymbols.canonical(properties.declaringJavaClass.name)
            return if (UpdatePopupRules.setting(enumClass, enumName) == UpdatePopupRules.COUPON) enumName else null
        }
        val getter = resolveIdMethod(properties) ?: return null
        val id = getter.invoke(properties) as? String ?: return null
        return if (UpdatePopupRules.queueSetting(id) == UpdatePopupRules.COUPON) id else null
    }

    private fun resolveIdMethod(properties: Any): Method? {
        val shared = propertyIdMethod
        if (shared != null && shared.declaringClass.isInstance(properties)) return shared
        val cls = properties.javaClass
        val cached = idMethods[cls]
        if (cached != null) return if (cached === MISSING_METHOD) null else cached
        val found = try {
            val m = cls.getMethod("getID")
            if (m.returnType == String::class.java && !Modifier.isStatic(m.modifiers)) m else null
        } catch (_: Throwable) {
            null
        }
        idMethods[cls] = found ?: MISSING_METHOD
        return found
    }

    private fun notifyIntercept(listener: Any?) {
        if (listener == null) return
        try {
            val shared = listenerInterceptMethod
            if (shared != null && shared.declaringClass.isInstance(listener)) {
                shared.invoke(listener)
                return
            }
            val cls = listener.javaClass
            val cached = interceptMethods[cls]
            val target = if (cached != null) {
                if (cached === MISSING_METHOD) null else cached
            } else {
                val found = try {
                    val m = cls.getMethod("intercept")
                    if (!Modifier.isStatic(m.modifiers)) m else null
                } catch (_: Throwable) {
                    null
                }
                interceptMethods[cls] = found ?: MISSING_METHOD
                found
            }
            target?.invoke(listener)
        } catch (error: Throwable) {
            logCapped("CouponPopup listener intercept failed: ${PrivacyRules.errorType(error)}")
        }
    }

    private fun notifyFailed(callback: Any?) {
        if (callback == null) return
        try {
            val cls = callback.javaClass
            val cached = failMethods[cls]
            val target = if (cached != null) {
                if (cached === MISSING_METHOD) null else cached
            } else {
                val found = try {
                    findInterfaceMethod(cls, "onFailed", String::class.java)
                        ?: cls.getMethod("onFailed", String::class.java).takeIf { !Modifier.isStatic(it.modifiers) }
                } catch (_: Throwable) {
                    null
                }
                failMethods[cls] = found ?: MISSING_METHOD
                found
            }
            target?.invoke(callback, "pulp_coupon_blocked")
        } catch (error: Throwable) {
            logCapped("CouponPopup callback onFailed failed: ${PrivacyRules.errorType(error)}")
        }
    }

    private fun logCapped(message: String) {
        if (suppressedLogs.incrementAndGet() <= MAX_SUPPRESSION_LOGS) {
            logAlways(message)
        }
    }

    companion object {
        private const val POP_PROXY = "com.dragon.read.pop.PopProxy"
        private const val PROPERTIES = "com.dragon.read.pop.IProperties"
        private const val LISTENER = "com.dragon.read.pop.IPopProxy\$IListener"
        private const val COUPON_RECEIVER = "com.dragon.read.component.biz.impl.ui.CouponPopReceiver"
        private const val MAX_SUPPRESSION_LOGS = 24
        private val MISSING_METHOD: Method = Any::class.java.getDeclaredMethod("hashCode")

        private fun findInterfaceMethod(cls: Class<*>, name: String, vararg params: Class<*>): Method? {
            var current: Class<*>? = cls
            while (current != null) {
                for (iface in current.interfaces) {
                    if (!Modifier.isPublic(iface.modifiers)) continue
                    try {
                        val m = iface.getMethod(name, *params)
                        if (!Modifier.isStatic(m.modifiers)) return m
                    } catch (_: NoSuchMethodException) {
                    }
                }
                current = current.superclass
            }
            return null
        }

        @JvmStatic
        fun findReceiverDispatchMethod(cls: Class<*>): Method? {
            val candidates = ArrayList<Method>(2)
            for (method in cls.declaredMethods) {
                if (isReceiverDispatchSignature(method.modifiers, method.returnType, method.parameterTypes)) {
                    if (method.name == "e") return method
                    candidates.add(method)
                }
            }
            return if (candidates.size == 1) candidates[0] else null
        }

        @JvmStatic
        fun isReceiverDispatchSignature(modifiers: Int, returnType: Class<*>, parameterTypes: Array<Class<*>>): Boolean =
            !Modifier.isStatic(modifiers) &&
                returnType == Void.TYPE &&
                parameterTypes.size == 3 &&
                parameterTypes[0] == String::class.java &&
                parameterTypes[1] == String::class.java
    }
}
