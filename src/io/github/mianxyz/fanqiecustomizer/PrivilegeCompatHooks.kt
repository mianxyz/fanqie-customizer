package io.github.mianxyz.fanqiecustomizer

import io.github.libxposed.api.XposedModule
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Direct hooks for non-obfuscated privilege and auto-read ad gates.
 *
 * Replaces runtime delegation to baseline-locked PrivilegeHooks.java (kept untouched for
 * HostBaselineEquivalenceTest). PrivilegeHooks relied on HostSymbols.matches(...) against
 * PrivilegeManager, which has no symbol-table rows for these un-obfuscated public methods,
 * causing 0 hooks to register on every non-baseline CN/GP build, and returned Boolean.TRUE
 * for int-returning isBookAdFree(String).
 *
 * Additionally handles the direct auto-read privilege ID lookup ("6836977122288866051"),
 * AutoReadingShowAd / inspireAdDisable gates, and the pre-accumulate reward bar across
 * CN 7.3.9.32-7.5.1.17 and GP 7.3.9.32-7.4.3.32.
 */
internal class PrivilegeCompatHooks(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader?
) {
    private val hitCounts = ConcurrentHashMap<String, AtomicInteger>()

    fun install() {
        var hits = 0
        var privilegeHooks = 0
        var autoReadHooks = 0
        privilegeHooks += hookPrivilegeManager()
        autoReadHooks += hookInspireAdDisable()
        autoReadHooks += hookAutoReadingShowAd()
        autoReadHooks += hookPreAccumulateView()
        hits = privilegeHooks + autoReadHooks
        host.log(
            "PrivilegeCompatHooks registered: $hits (privilege=$privilegeHooks autoread=$autoReadHooks" +
                " optAutoRead=${host.on("unlimited_autoread")}" +
                " optListen=${host.on("unlimited_listen")}" +
                " optReaderAds=${host.on("hide_reader_ads")})"
        )
    }

    private fun hookPrivilegeManager(): Int {
        val cls = try {
            Class.forName(PRIVILEGE_IMPL, false, loader)
        } catch (error: Throwable) {
            host.log("PrivilegeCompatHooks class unavailable: ${PrivacyRules.errorType(error)}")
            return 0
        }
        var count = 0
        for (method in cls.declaredMethods) {
            if (Modifier.isStatic(method.modifiers) || Modifier.isAbstract(method.modifiers)) continue
            val name = method.name
            val params = method.parameterTypes
            if (params.isEmpty() && method.returnType == Boolean::class.javaPrimitiveType &&
                PrivilegeRules.isManagedZeroArgMethod(name)
            ) {
                count += installBoolMethod(method, "PrivilegeManager.$name") {
                    PrivilegeRules.decideZeroArg(
                        name,
                        host.on("enabled"),
                        host.on("unlimited_autoread"),
                        host.on("unlimited_listen"),
                        host.on("hide_reader_ads")
                    ) == PrivilegeRules.BoolDecision.RETURN_TRUE
                }
            } else if (params.size == 1 && params[0] == String::class.java) {
                when {
                    name == "isNoAd" && method.returnType == Boolean::class.javaPrimitiveType -> {
                        count += installBoolMethod(method, "PrivilegeManager.isNoAd") {
                            PrivilegeRules.shouldForceNoAd(
                                host.on("enabled"),
                                host.on("unlimited_autoread"),
                                host.on("unlimited_listen"),
                                host.on("hide_reader_ads")
                            )
                        }
                    }
                    name == "isBookAdFree" && method.returnType == Int::class.javaPrimitiveType -> {
                        count += installIntMethod(method, "PrivilegeManager.isBookAdFree", 1) {
                            PrivilegeRules.shouldForceNoAd(
                                host.on("enabled"),
                                host.on("unlimited_autoread"),
                                host.on("unlimited_listen"),
                                host.on("hide_reader_ads")
                            )
                        }
                    }
                    name == "hasPrivilege" && method.returnType == Boolean::class.javaPrimitiveType -> {
                        count += installHook(method, "PrivilegeManager.hasPrivilege") { chain ->
                            val id = chain.getArg(0) as? String
                            if (PrivilegeRules.shouldSpoofPrivilegeId(id, host.on("enabled"), host.on("unlimited_autoread"))) {
                                recordHit("PrivilegeManager.hasPrivilege(autoPage)")
                                java.lang.Boolean.TRUE
                            } else {
                                chain.proceed()
                            }
                        }
                    }
                    name == "getPrivilege" -> {
                        count += hookGetPrivilege(method)
                    }
                }
            }
        }
        return count
    }

    private fun hookGetPrivilege(method: Method): Int {
        val modelCls = try {
            Class.forName(PRIVILEGE_MODEL, false, loader)
        } catch (error: Throwable) {
            host.log("PrivilegeCompatHooks model unavailable: ${PrivacyRules.errorType(error)}")
            return 0
        }
        if (method.returnType != modelCls) return 0
        val factory = try {
            ModelFactory.resolve(modelCls)
        } catch (error: Throwable) {
            host.log("PrivilegeCompatHooks model factory unavailable: ${PrivacyRules.errorType(error)}")
            return 0
        }
        return installHook(method, "PrivilegeManager.getPrivilege") { chain ->
            val id = chain.getArg(0) as? String
            if (!PrivilegeRules.shouldSpoofPrivilegeId(id, host.on("enabled"), host.on("unlimited_autoread"))) {
                return@installHook chain.proceed()
            }
            val spoofed = try {
                factory.createAutoPageForever(System.currentTimeMillis())
            } catch (error: Throwable) {
                host.log("PrivilegeCompatHooks model create failed: ${PrivacyRules.errorType(error)}")
                null
            }
            if (spoofed != null) {
                recordHit("PrivilegeManager.getPrivilege(autoPage)")
                spoofed
            } else {
                chain.proceed()
            }
        }
    }

    private fun hookInspireAdDisable(): Int {
        return try {
            val cls = Class.forName(NS_AD_IMPL, false, loader)
            val method = cls.getDeclaredMethod("inspireAdDisable")
            if (method.returnType != Boolean::class.javaPrimitiveType ||
                Modifier.isStatic(method.modifiers) || Modifier.isAbstract(method.modifiers)
            ) return 0
            installBoolMethod(method, "NsAdImpl.inspireAdDisable") {
                PrivilegeRules.shouldDisableAutoReadAds(host.on("enabled"), host.on("unlimited_autoread"))
            }
        } catch (error: Throwable) {
            host.log("PrivilegeCompatHooks inspireAdDisable unavailable: ${PrivacyRules.errorType(error)}")
            0
        }
    }

    private fun hookAutoReadingShowAd(): Int {
        return try {
            val cls = Class.forName(AUTO_READING_SHOW_AD, false, loader)
            val getter = cls.getDeclaredMethod("get")
            if (getter.returnType != cls || !Modifier.isStatic(getter.modifiers)) return 0
            val ctor = cls.getDeclaredConstructor(
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType
            ).apply { isAccessible = true }
            val disabled = ctor.newInstance(true, false)
            val inspireField = cls.getDeclaredField("inspireAdDisable").apply { isAccessible = true }
            val insertField = cls.getDeclaredField("insertAdEnable").apply { isAccessible = true }
            if (!inspireField.getBoolean(disabled) || insertField.getBoolean(disabled)) {
                host.log("PrivilegeCompatHooks AutoReadingShowAd field order mismatch; skipping")
                return 0
            }
            val hooked = installHook(getter, "AutoReadingShowAd.get") { chain ->
                if (PrivilegeRules.shouldDisableAutoReadAds(host.on("enabled"), host.on("unlimited_autoread"))) {
                    recordHit("AutoReadingShowAd.get")
                    disabled
                } else {
                    chain.proceed()
                }
            }
            if (hooked > 0) deoptimizeAutoReadingCallers()
            hooked
        } catch (error: Throwable) {
            host.log("PrivilegeCompatHooks AutoReadingShowAd unavailable: ${PrivacyRules.errorType(error)}")
            0
        }
    }

    private fun deoptimizeAutoReadingCallers() {
        val targets = arrayOf(
            "com.dragon.read.reader.ad.AdLine" to arrayOf("X0", "Z0"),
            "com.dragon.read.reader.ad.ReaderAdManager" to arrayOf("isTopReaderAutoMode", "n"),
            "com.dragon.read.reader.ad.naturalflow.ui.NaturalFlowDynamicLine" to arrayOf("p1", "v1"),
            "com.dragon.read.ad.brand.model.ReaderAdPageData" to arrayOf("h", "J"),
            "com.dragon.read.reader.depend.interceptors.b" to arrayOf("b", "c"),
            "com.dragon.read.reader.depend.interceptors.c" to arrayOf("b", "c")
        )
        for ((className, names) in targets) {
            try {
                val cls = Class.forName(className, false, loader)
                for (method in cls.declaredMethods) {
                    if (names.contains(method.name) && !Modifier.isAbstract(method.modifiers)) {
                        module.deoptimize(method)
                    }
                }
            } catch (_: Throwable) {
                // Best-effort ART inlining guard; older builds may rename one of these callers.
            }
        }
    }

    private fun hookPreAccumulateView(): Int {
        return try {
            val cls = Class.forName(PRE_ACCUMULATE_VIEW, false, loader)
            val method = cls.getDeclaredMethod("e")
            if (method.returnType != Boolean::class.javaPrimitiveType ||
                Modifier.isStatic(method.modifiers) || Modifier.isAbstract(method.modifiers)
            ) return 0
            installHook(method, "PreAccumulate.e") { chain ->
                if (PrivilegeRules.shouldDisableAutoReadAds(host.on("enabled"), host.on("unlimited_autoread"))) {
                    recordHit("PreAccumulate.e")
                    java.lang.Boolean.FALSE
                } else {
                    chain.proceed()
                }
            }
        } catch (error: Throwable) {
            host.log("PrivilegeCompatHooks PreAccumulate unavailable: ${PrivacyRules.errorType(error)}")
            0
        }
    }

    private fun installBoolMethod(method: Method, label: String, forceTrue: () -> Boolean): Int =
        installHook(method, label) { chain ->
            if (forceTrue()) {
                recordHit(label)
                java.lang.Boolean.TRUE
            } else {
                chain.proceed()
            }
        }

    private fun installIntMethod(method: Method, label: String, value: Int, force: () -> Boolean): Int {
        val boxed = Integer.valueOf(value)
        return installHook(method, label) { chain ->
            if (force()) {
                recordHit(label)
                boxed
            } else {
                chain.proceed()
            }
        }
    }

    private fun installHook(
        method: Method,
        label: String,
        handler: (io.github.libxposed.api.XposedInterface.Chain) -> Any?
    ): Int {
        return try {
            method.isAccessible = true
            module.hook(method).intercept(handler)
            1
        } catch (error: Throwable) {
            host.log("PrivilegeCompatHooks hook failed: $label ${PrivacyRules.errorType(error)}")
            0
        }
    }

    private fun recordHit(label: String) {
        if (!host.on("debug")) return
        val counter = hitCounts.computeIfAbsent(label) { AtomicInteger() }
        val hit = counter.incrementAndGet()
        if (hit <= LOG_FIRST || hit % LOG_EVERY == 0) {
            host.log("PrivilegeCompatHooks hit: $label (hit=$hit)")
        }
    }

    private class ModelFactory(
        private val ctor: Constructor<*>,
        private val setId: Method,
        private val setIsForever: Method,
        private val setLeftTime: Method,
        private val setExpireTime: Method
    ) {
        fun createAutoPageForever(nowMillis: Long): Any {
            val model = ctor.newInstance()
            setId.invoke(model, PrivilegeRules.AUTO_PAGE_PRIVILEGE_ID)
            setIsForever.invoke(model, 1)
            setLeftTime.invoke(model, PrivilegeRules.FOREVER_SECONDS)
            setExpireTime.invoke(model, PrivilegeRules.expireTimeSeconds(nowMillis))
            return model
        }

        companion object {
            fun resolve(modelCls: Class<*>): ModelFactory {
                val ctor = modelCls.getDeclaredConstructor().apply { isAccessible = true }
                val setId = modelCls.getDeclaredMethod("setId", String::class.java).apply { isAccessible = true }
                val setIsForever = modelCls.getDeclaredMethod("setIsForever", Int::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                val setLeftTime = modelCls.getDeclaredMethod("setLeftTime", Long::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                val setExpireTime = modelCls.getDeclaredMethod("setExpireTime", Long::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                return ModelFactory(ctor, setId, setIsForever, setLeftTime, setExpireTime)
            }
        }
    }

    companion object {
        private const val PRIVILEGE_IMPL = "com.dragon.read.component.biz.impl.privilege.PrivilegeManager"
        private const val PRIVILEGE_MODEL = "com.dragon.read.user.model.PrivilegeInfoModel"
        private const val NS_AD_IMPL = "com.dragon.read.component.biz.impl.NsAdImpl"
        private const val AUTO_READING_SHOW_AD = "com.dragon.read.base.ssconfig.model.AutoReadingShowAd"
        private const val PRE_ACCUMULATE_VIEW = "com.dragon.read.reader.ad.autoread.AdAutoReadPreAccumulateViewProvider"
        private const val LOG_FIRST = 3
        private const val LOG_EVERY = 200
    }
}
