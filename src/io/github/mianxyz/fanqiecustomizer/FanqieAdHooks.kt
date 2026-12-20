package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import android.view.View
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Passive ad-gate hooks and position filtering adapted from afwfv/FanqieHook
 * (Copyright (c) 2026 afwfv, MIT License, commit 9f964049ede7e8f10c93f23e2802b9db4502e470:
 * app/src/main/java/dev/operit/fanqiehook/hooks/AdHooks.kt).
 * See docs/licenses/LICENSE-MIT-FANQIEHOOK.txt and docs/THIRD_PARTY_NOTICES.md.
 *
 * All hooks are gated on Pulp's existing switches (`enabled`, `hide_reader_ads`,
 * `hide_splash_ad`, `hide_banner`), deoptimize hot gates so ART cannot inline past
 * them, preserve user-initiated reward/coin positions, and never bypass install attribution.
 */
class FanqieAdHooks internal constructor(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader?,
    private val hostPackage: String,
    private val versionCode: Long
) {
    private val positionHitsByClass = ConcurrentHashMap<String, ConcurrentHashMap<String, AtomicInteger>>()

    fun install() {
        val hideReader = host.on("hide_reader_ads")
        val hideSplash = host.on("hide_splash_ad")
        val hideBanner = host.on("hide_banner")
        if (!host.on("enabled") || (!hideReader && !hideSplash && !hideBanner)) return

        var installed = 0
        if (hideReader || hideSplash) {
            installed += installPositionFilter(NS_AD, false)
            val impl = FanqieAdPositionRules.adConfigImpl(hostPackage, versionCode)
            if (impl != null) installed += installPositionFilter(impl, true)
        }
        if (hideReader) {
            installed += returnConst(NS_AD, "needReadFlowAdLine", false, READER_CLIENT)
            installed += returnConst(NS_AD, "canReaderVideoAdShow", false)
            installed += returnConst(NS_AD, "checkCanShowTopViewInMainPage", false, ABS_ACTIVITY)
            installed += returnConst(NS_AD, "checkCanShowTopViewInReader", false, ABS_ACTIVITY, READER_CLIENT, String::class.java.name)
            installed += returnConst(NS_AD, "enableRequestAudioInfoFlowAd", false)
            installed += returnConst(NS_AD, "enableRequestAudioPatchAd", false)
            installed += returnConst(NS_AD, "disableAdGift", true)
            installed += returnConst(NS_AD, "disableBannerDismissAnimation", true)
            installed += returnConst(READER_AD_MGR, "needInterceptFetchAd", true, String::class.java.name)
            installed += returnConst(SERIES_PAUSE, "enablePauseAd", false)
            installed += returnConstIgnoringParams(SERIES_PAUSE, "canShowPauseAd", 1, false)
            val flow = FanqieAdPositionRules.seriesFlowMethod(hostPackage, versionCode)
            if (flow != null) installed += returnStaticConst(EXPERIMENT, flow, false)
            val landscape = FanqieAdPositionRules.landscapeInsertMethod(hostPackage, versionCode)
            if (landscape != null) installed += returnStaticConst(EXPERIMENT, landscape, false)
        }
        if (hideBanner || hideReader) {
            installed += returnConst(SERIES_BANNER, "enableBanner", false)
            installed += returnConst(SERIES_BANNER, "enableSdkSettings", false)
        }
        if (hideSplash) {
            installed += returnConst(UTILS_DEPEND, "canShowScreenAd", false, Any::class.java.name)
            installed += installScreenAdManagerGates()
            installed += returnStaticConst(BRAND_TOPVIEW, "c", false, ABS_ACTIVITY)
            installed += returnConst(NS_AD, "enableSeriesFeedTopViewAd", false)
            installed += suppressVoid(NS_AD, "openOpeningScreenAdActivity", Context::class.java.name, PAGE_RECORDER)
            installed += suppressVoid(SPLASH_ACTIVITY, "showBrandAdView", View::class.java.name)
            installed += suppressVoid(SPLASH_ACTIVITY, "showImcSplashView", View::class.java.name)
            installed += suppressVoid(SPLASH_ACTIVITY, "showNaturalAdView", View::class.java.name)
        }
        host.log("FanqieAdHooks registered: $installed (reader=$hideReader splash=$hideSplash banner=$hideBanner)")
    }

    private fun installPositionFilter(className: String, requireApi: Boolean): Int {
        return try {
            val cls = Class.forName(className, false, loader)
            if (requireApi) {
                val api = Class.forName(AD_CONFIG_API, false, loader)
                if (!api.isAssignableFrom(cls)) return 0
            }
            val method = cls.getDeclaredMethod("checkAdAvailable", String::class.java, String::class.java)
            if (method.returnType != Boolean::class.javaPrimitiveType || Modifier.isStatic(method.modifiers)) return 0
            method.isAccessible = true
            val classHits = positionHitsByClass.computeIfAbsent(className) { ConcurrentHashMap() }
            module.hook(method).intercept { chain ->
                val position = chain.getArg(0) as? String ?: ""
                val block = FanqieAdPositionRules.shouldBlock(
                    host.on("enabled"), host.on("hide_reader_ads"), host.on("hide_splash_ad"), position
                )
                val counter = classHits[position] ?: if (classHits.size < MAX_TRACKED_POSITIONS) {
                    classHits.computeIfAbsent(position) { AtomicInteger() }
                } else null
                if (counter != null) {
                    val hit = counter.incrementAndGet()
                    if (host.on("debug") && (hit <= LOG_FIRST || hit % LOG_EVERY == 0)) {
                        host.log(
                            "${if (block) "Blocked" else "Allowed"} ad position=$position" +
                                " kind=${FanqieAdPositionRules.classify(position)}" +
                                " via $className.checkAdAvailable (hit=$hit)"
                        )
                    }
                }
                if (block) java.lang.Boolean.FALSE else chain.proceed()
            }
            module.deoptimize(method)
            1
        } catch (error: Throwable) {
            host.log("FanqieAdHooks position-filter unavailable: $className ${PrivacyRules.errorType(error)}")
            0
        }
    }

    private fun installScreenAdManagerGates(): Int {
        var count = 0
        try {
            val api = Class.forName(SCREEN_AD_API, false, loader)
            val impl = HostSymbols.type("mb3.f", loader)
            if (!api.isAssignableFrom(impl)) return 0
            for (method in impl.declaredMethods) {
                if (method.parameterCount != 0 || method.returnType != Boolean::class.javaPrimitiveType ||
                    Modifier.isStatic(method.modifiers) || Modifier.isAbstract(method.modifiers)
                ) {
                    continue
                }
                method.isAccessible = true
                module.hook(method).intercept { chain ->
                    if (host.on("enabled") && host.on("hide_splash_ad")) java.lang.Boolean.FALSE else chain.proceed()
                }
                module.deoptimize(method)
                count++
            }
        } catch (error: Throwable) {
            host.log("FanqieAdHooks screen-ad-manager unavailable: ${PrivacyRules.errorType(error)}")
        }
        return count
    }

    private fun returnConst(className: String, methodName: String, value: Boolean, vararg paramNames: String): Int =
        hookBoolean(className, methodName, false, value, *paramNames)

    private fun returnStaticConst(className: String, methodName: String, value: Boolean, vararg paramNames: String): Int =
        hookBoolean(className, methodName, true, value, *paramNames)

    private fun hookBoolean(
        className: String,
        methodName: String,
        wantStatic: Boolean,
        value: Boolean,
        vararg paramNames: String
    ): Int {
        return try {
            val cls = Class.forName(className, false, loader)
            val params = Array(paramNames.size) { i -> Class.forName(paramNames[i], false, loader) }
            val method = cls.getDeclaredMethod(methodName, *params)
            if (method.returnType != Boolean::class.javaPrimitiveType ||
                Modifier.isStatic(method.modifiers) != wantStatic ||
                Modifier.isAbstract(method.modifiers)
            ) return 0
            method.isAccessible = true
            module.hook(method).intercept { value }
            module.deoptimize(method)
            1
        } catch (error: Throwable) {
            host.log("FanqieAdHooks gate unavailable: $className.$methodName ${PrivacyRules.errorType(error)}")
            0
        }
    }

    private fun returnConstIgnoringParams(className: String, methodName: String, paramCount: Int, value: Boolean): Int {
        try {
            val cls = Class.forName(className, false, loader)
            for (method in cls.declaredMethods) {
                if (methodName != method.name || method.parameterCount != paramCount ||
                    method.returnType != Boolean::class.javaPrimitiveType ||
                    Modifier.isStatic(method.modifiers) || Modifier.isAbstract(method.modifiers)
                ) continue
                method.isAccessible = true
                module.hook(method).intercept { value }
                module.deoptimize(method)
                return 1
            }
        } catch (error: Throwable) {
            host.log("FanqieAdHooks gate unavailable: $className.$methodName ${PrivacyRules.errorType(error)}")
        }
        return 0
    }

    private fun suppressVoid(className: String, methodName: String, vararg paramNames: String): Int {
        return try {
            val cls = Class.forName(className, false, loader)
            val params = Array(paramNames.size) { i -> Class.forName(paramNames[i], false, loader) }
            val method = cls.getDeclaredMethod(methodName, *params)
            if (method.returnType != Void.TYPE || Modifier.isAbstract(method.modifiers)) return 0
            method.isAccessible = true
            module.hook(method).intercept { null }
            module.deoptimize(method)
            1
        } catch (error: Throwable) {
            host.log("FanqieAdHooks void gate unavailable: $className.$methodName ${PrivacyRules.errorType(error)}")
            0
        }
    }

    companion object {
        private const val NS_AD = "com.dragon.read.component.biz.impl.NsAdImpl"
        private const val READER_AD_MGR = "com.dragon.read.reader.ad.ReaderAdManager"
        private const val SERIES_PAUSE = "com.dragon.read.ad.onestop.seriespause.impl.SeriesPauseAdImpl"
        private const val SERIES_BANNER = "com.dragon.read.ad.onestop.seriesbanner.config.SeriesBannerAdConfig"
        private const val SPLASH_ACTIVITY = "com.dragon.read.ad.openingscreenad.OpeningScreenADActivity"
        private const val BRAND_TOPVIEW = "com.dragon.read.ad.splash.BrandTopViewDisplayStrategy"
        private const val EXPERIMENT = "com.dragon.read.reader.ad.experiment.ExperimentUtil"
        private const val AD_CONFIG_API = "com.dragon.read.ad.manager.NsAdConfigManagerApi"
        private const val SCREEN_AD_API = "com.dragon.read.ad.screen.IActivityScreenAdManager"
        private const val UTILS_DEPEND = "com.dragon.read.component.NsUtilsDependImpl"
        private const val ABS_ACTIVITY = "com.dragon.read.base.AbsActivity"
        private const val READER_CLIENT = "com.dragon.reader.lib.ReaderClient"
        private const val PAGE_RECORDER = "com.dragon.read.report.PageRecorder"
        private const val LOG_FIRST = 3
        private const val LOG_EVERY = 200
        private const val MAX_TRACKED_POSITIONS = 256
    }
}
