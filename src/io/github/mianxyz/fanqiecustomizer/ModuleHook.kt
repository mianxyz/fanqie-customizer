package io.github.mianxyz.fanqiecustomizer

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.app.BroadcastOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

class ModuleHook : XposedModule() {
    private val flags = HashMap<String, Boolean>()
    /** 整型参数（滑块）。与 flags 同批读取，缺省用 Rules.intDefault。 */
    private val ints = HashMap<String, Int>()
    private val logged: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val classRules = HashMap<Class<*>, String?>()
    private val originalVisibility = WeakHashMap<View, Int>()
    private val resourceNames = WeakHashMap<android.content.res.Resources, MutableMap<Int, String?>>()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var installed = false
    private var appContext: Application? = null
    private var processName: String? = null
    private val businessConfig = BookmallBusinessConfig()
    private var features: FeatureHooks? = null
    private var lifecycle: Lifecycle? = null
    private var books: BookTools? = null
    private var liveLaunches: ReaderLiveLaunchHooks? = null
    private var bottomNavigation: BottomNavigationHooks? = null
    private val forcedHidden: MutableMap<View, String> = Collections.synchronizedMap(WeakHashMap())
    private val mineRoots: MutableSet<View> = Collections.newSetFromMap(Collections.synchronizedMap(WeakHashMap()))
    /** 玻璃模块实例，供书城 Fragment 可见时补扫一次。 */
    private var glassSurfaces: GlassSurfaces? = null

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        processName = param.processName
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        // 只要求「包名是宿主」，进程名不再强制相等。
        // 主进程的 processName 在不同框架/版本下可能是 "com.dragon.read"
        // 或带后缀，强制相等会让入口彻底不匹配、模块完全不生效。
        // 子进程是否处理由各 Hook 自行按需判断。
        if (!Rules.isTargetPackage(param.packageName)) return
        if (!param.isFirstPackage) return
        try {
            val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
            hook(attach).intercept { chain ->
                val result = chain.proceed()
                if (!installed) {
                    installed = true
                    val app = chain.thisObject as Application
                    val ctx = chain.getArg(0) as Context
                    // 在 attach 之后同步安装全部 Hook（libxposed API 102 允许拦截回调内重入安装）。
                    logMessage("Attach reached; installing hooks")
                    try {
                        installAll(app, ctx)
                    } catch (error: Throwable) {
                        logMessage("Install FAILED: ${error.javaClass.name}: ${error.message}")
                    }
                }
                result
            }
        } catch (error: Throwable) {
            logMessage("Application hook failed: ${PrivacyRules.errorType(error)}")
        }
    }

    /**
     * 在 attach 之后同步安装全部 Hook。
     * 结构回到 5.0.5 的已验证形态：配置先就位，然后把各组 Hook 装上。
     */
    private fun installAll(app: Application, ctx: Context) {
        appContext = app
        val start = SystemClock.uptimeMillis()
        loadSettings(ctx)
        logMessage("Settings ready: bool=${flags.size} int=${ints.size} enabled=${on("enabled")}")
        if (!on("enabled")) {
            logMessage("Customizations disabled by configuration (enabled=false); hot hooks=0")
            logMessage("All hooks installed in ${SystemClock.uptimeMillis() - start}ms")
            return
        }
        try {
            installRest(app, ctx)
        } catch (error: Throwable) {
            logMessage("Install FAILED: ${error.javaClass.name}: ${error.message}")
        }
        logMessage("All hooks installed in ${SystemClock.uptimeMillis() - start}ms")
    }

    /**
     * 单个 Hook 组的安装隔离：失败只记日志，不影响其它功能，并记录每组耗时。
     */
    private fun installQuietly(name: String, action: Runnable) {
        val start = SystemClock.uptimeMillis()
        try {
            action.run()
        } catch (error: Throwable) {
            logMessage("Hook group '$name' FAILED: ${error.javaClass.name}: ${error.message}")
        }
        val cost = SystemClock.uptimeMillis() - start
        logMessage("Hook group '$name' done in ${cost}ms")
    }

    @Throws(Throwable::class)
    private fun installRest(app: Application, context: Context) {
        var hostPackage: String? = null
        var versionCode = 0L
        try {
            val fromContext = context.packageName
            if (Rules.isTargetPackage(fromContext)) hostPackage = fromContext
            if (hostPackage == null) {
                for (candidate in Rules.TARGET_PACKAGES) {
                    try {
                        context.packageManager.getPackageInfo(candidate, 0)
                        hostPackage = candidate
                        break
                    } catch (_: Throwable) {
                    }
                }
            }
            if (hostPackage == null) {
                logMessage("Host package not resolved; using ${Rules.TARGET}")
                hostPackage = Rules.TARGET
            }
            val info = context.packageManager.getPackageInfo(hostPackage, 0)
            versionCode = info.longVersionCode
            val versionName = info.versionName
            if (!Rules.supportedPackage(hostPackage, versionCode)) {
                logMessage("Untested version $versionName ($versionCode); installing anyway")
            }
        } catch (error: Throwable) {
            logMessage("Version probe failed (${PrivacyRules.errorType(error)}); continuing with $hostPackage")
        }
        val resolvedPkg = hostPackage ?: Rules.TARGET
        if (Legacy60832Hooks.isLegacy60832(resolvedPkg, versionCode)) {
            Handler(Looper.getMainLooper()).post {
                try {
                    app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                        override fun onActivityResumed(a: Activity) {
                            val cls = a.javaClass.name
                            if (cls == "com.dragon.read.pages.splash.SplashActivity" ||
                                cls == "com.dragon.read.ad.openingscreenad.OpeningScreenADActivity"
                            ) {
                                ControlCatalog.reportHit(app, cls)
                            }
                        }

                        override fun onActivityCreated(a: Activity, b: Bundle?) {}
                        override fun onActivityStarted(a: Activity) {}
                        override fun onActivityPaused(a: Activity) {}
                        override fun onActivityStopped(a: Activity) {}
                        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
                        override fun onActivityDestroyed(a: Activity) {}
                    })
                } catch (_: Throwable) {
                }
            }
            Legacy60832Hooks.install(this, app, context.classLoader, object : Legacy60832Hooks.Host {
                override fun on(key: String): Boolean = this@ModuleHook.on(key)
                override fun intValue(key: String): Int = this@ModuleHook.intValue(key)
                override fun snapshot(): Map<String, Boolean> = HashMap(flags)
                override fun log(message: String) = logMessage(message)
                override fun hide(view: View, reason: String) {
                    if (Looper.myLooper() == Looper.getMainLooper()) this@ModuleHook.hide(view, reason)
                    else mainHandler.post { this@ModuleHook.hide(view, reason) }
                }
            })
            logMessage("Pulp legacy 6.0.8.32 loaded for $resolvedPkg code=$versionCode")
            return
        }
        if (HostSymbolData.index(resolvedPkg, versionCode) >= 0) {
            if (!(Rules.TARGET == resolvedPkg && versionCode == 73932L)) {
                HostSymbolData.registerCurrent(resolvedPkg, versionCode)
            }
        } else if (Rules.isTargetPackage(resolvedPkg)) {
            HostAutoAdapter.registerFallback(
                resolvedPkg, versionCode, context.classLoader,
                { name -> hasAnyResource(context, resolvedPkg, name) },
                this::logMessage
            )
        }
        HostSymbols.initialize(resolvedPkg, versionCode, context.classLoader, this::logMessage)
        HostTheme.init(context.classLoader)
        val lifecycleRef = Lifecycle()
        lifecycle = lifecycleRef
        mainHandler.post {
            try {
                app.registerActivityLifecycleCallbacks(lifecycleRef)
            } catch (error: Throwable) {
                logMessage("Lifecycle register failed: ${PrivacyRules.errorType(error)}")
            }
        }
        val bookTools = BookTools(
            this,
            object : BookTools.Host {
                override fun on(key: String): Boolean = this@ModuleHook.on(key)
                override fun log(message: String) = logOnce(message)
            },
            context.classLoader
        )
        books = bookTools
        if (flags.isNotEmpty() && !on("enabled")) {
            logMessage("Customizations disabled by configuration (enabled=false).")
            return
        }
        if (HostSymbols.books() != null && on("book_download")) {
            try {
                if (app.packageName == Application.getProcessName()) {
                    try {
                        ShelfPanel.install(this, app)
                    } catch (e: Throwable) {
                        logOnce("Shelf downloads unavailable: ${PrivacyRules.errorType(e)}")
                    }
                }
                val result = context.classLoader.loadClass("com.dragon.read.reader.ui.ReaderActivity")
                    .getMethod("onActivityResult", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Intent::class.java)
                hook(result).intercept { chain ->
                    val c = lifecycleRef.controllers[chain.thisObject]
                    if (c?.offline?.picked(chain.getArg(0) as Int, chain.getArg(1) as Int, chain.getArg(2) as? Intent) == true) {
                        return@intercept null
                    }
                    chain.proceed()
                }
            } catch (_: Throwable) {
                logOnce("Book export picker unavailable")
            }
        }
        if (flags.isEmpty()) logMessage("No settings were loaded; installing hooks with defaults.")
        logMessage(
            "Feature keys: barFloat=${on("glass_bottom_bar_floating")}" +
                " barDock=${on("glass_bottom_bar_docked")}" +
                " barIcons=${on(LegacyTabIcons.KEY)}" +
                " style=${intValue("glass_bar_style")}" +
                " top=${on("glass_top_bar")}" +
                " search=${on("hide_search_bar")}" +
                " refresh=${on("refresh_confirm")}" +
                " listen=${on("unlimited_listen")} autoread=${on("unlimited_autoread")} localTts=${on(LocalTtsHooks.KEY_SETTING)}"
        )
        logMessage(
            "Bar params: alpha=${intValue("glass_bar_alpha")}" +
                " blur=${intValue("glass_bar_blur")}" +
                " corner=${intValue("glass_bar_corner")}" +
                " margin=${intValue("glass_bar_margin")}" +
                " bottom=${intValue("glass_bar_bottom")}"
        )
        ScrollWorkGate.install(this)
        ScrollWorkGate.observeRecycler(this, context.classLoader)
        bookTools.install()
        val host = object : NativeUiHooks.Host {
            override fun on(key: String): Boolean = this@ModuleHook.on(key)
            override fun intValue(key: String): Int = this@ModuleHook.intValue(key)
            override fun log(text: String) {
                recordCatalogLog(text)
                logOnce(text)
            }

            override fun forceHide(view: View, reason: String) {
                forcedHidden[view] = reason
                if (Looper.myLooper() == Looper.getMainLooper()) hide(view, reason)
                else mainHandler.post { hide(view, reason) }
            }

            override fun dataChanged() {
                mainHandler.post {
                    for (c in lifecycleRef.controllers.values) c.schedule()
                }
            }

            override fun mineRoot(root: View) {
                mineRoots.add(root)
                ControlCatalog.reportHit(appContext, "com.dragon.read.component.biz.impl.mine.FanqieMineFragmentV2")
                logOnce("Native mine root registered: ${root.javaClass.name}")
            }

            override fun pageShown(name: String?) {
                if (name != null) {
                    if (name.contains("NewBookMallFragment")) {
                        ControlCatalog.reportHit(appContext, "com.dragon.read.component.biz.impl.NewBookMallFragment")
                    } else if (name.contains("FanqieMineFragmentV2")) {
                        ControlCatalog.reportHit(appContext, "com.dragon.read.component.biz.impl.mine.FanqieMineFragmentV2")
                    }
                }
                logOnce("Visible fragment: $name")
                GlobalGlassSurfaces.pageChanged()
                val current = lifecycleRef.resumedActivity
                if (current != null) glassSurfaces?.markTransition(current)
                for (c in lifecycleRef.controllers.values) {
                    if (on("debug")) c.diagnosed = false
                    c.schedule(1200L)
                }
                if (name != null && name.contains("Shelf")) {
                    val shelfAct = lifecycleRef.resumedActivity
                    if (shelfAct != null) mainHandler.post {
                        if (!shelfAct.isDestroyed && lifecycleRef.resumedActivity === shelfAct) {
                            ShelfPanel.refresh(shelfAct)
                        }
                    }
                }
                if (name != null && name.contains("NewBookMallFragment") && glassSurfaces != null) {
                    if (current != null) mainHandler.post {
                        if (!current.isDestroyed && lifecycleRef.resumedActivity === current) {
                            glassSurfaces?.scan(current)
                        }
                    }
                }
            }

            override fun readerVisible(): Boolean {
                val current = lifecycleRef.resumedActivity
                return current != null && BookRules.isReaderPage(current.javaClass.name)
            }

            override fun tabletLayout(): Boolean {
                val current = lifecycleRef.resumedActivity
                val owner: Context = current ?: context
                return TabletRules.layout(owner.resources.configuration.smallestScreenWidthDp)
            }
        }
        val enabled = flags.keys.filter { on(it) }.sorted()
        logOnce("Enabled settings: $enabled")
        installQuietly("mine-reading-preview") { installReadingPreview(context.classLoader) }
        StartupTabHooks(this, host, context.classLoader).install()
        bottomNavigation = BottomNavigationHooks(this, host, context.classLoader).also { it.install() }
        UpdatePopupHooks(this, host, context.classLoader).install()
        installQuietly("coupon-popup") {
            CouponPopupHooks(this, host, context.classLoader, this::logMessage).install()
        }
        DramaResumeHooks(this, host, context.classLoader).install()
        PostShortcutHooks(this, host, context.classLoader).install()
        ReaderBannerHooks(this, host, context.classLoader).install()
        ReaderAdHooks(this, host, context.classLoader).install()
        installQuietly("fanqie-ad-gates") {
            FanqieAdHooks(this, host, context.classLoader, resolvedPkg, versionCode).install()
        }
        installQuietly("reader-drama-promotion") {
            ReaderDramaPromotionHooks(this, host, context.classLoader).install()
        }
        installQuietly("splash") {
            if (on("hide_splash_ad")) SplashAdHooks(this, host, context.classLoader).install()
        }
        installQuietly("statusbar") {
            if (on("hide_status_bar")) ImmersiveHooks(this, host, context.classLoader).install()
        }
        installQuietly("glass") {
            if (on("glass_bottom_bar_floating") || on("glass_bottom_bar_docked") || on("glass_top_bar")) {
                glassSurfaces = GlassSurfaces(this, host, context.classLoader, app).also { it.install() }
            }
        }
        val businessHost = object : FeatureHooks.Host {
            override fun on(key: String): Boolean = businessOn(key)
            override fun intValue(key: String): Int = businessConfig.intValue(key) ?: this@ModuleHook.intValue(key)
            override fun log(text: String) = logMessage(text)
            override fun forceHide(view: View, reason: String) = host.forceHide(view, reason)
            override fun dataChanged() = host.dataChanged()
        }
        installQuietly("global-glass") {
            GlobalGlassSurfaces(this, businessHost, context.classLoader).install(app)
        }
        businessConfig.install(this, app, this::logMessage)
        installQuietly("bookmall-business") {
            BookmallBusinessViews(businessHost).install(app)
        }
        installQuietly("bookmall-gap") {
            BookmallGapFix(this, businessHost, context.classLoader).install()
        }
        installQuietly("refresh") {
            RefreshConfirm(this, businessHost, context.classLoader).install()
        }
        installQuietly("privilege") {
            if (on("unlimited_listen") || on("unlimited_autoread") || on("hide_reader_ads")) {
                PrivilegeCompatHooks(this, host, context.classLoader).install()
            }
        }
        installQuietly("local-tts") {
            if (on(LocalTtsHooks.KEY_SETTING)) {
                LocalTtsHooks(this, host, context.classLoader).install()
            }
        }
        installQuietly("reader-layout") {
            if (on("reader_custom_layout")) {
                ReaderLayoutHooks(this, host, context.classLoader, context).install()
            }
        }
        installQuietly("host-theme") {
            if (on(HostThemeRules.ENABLED_KEY)) {
                HostThemeHooks(this, host, context.classLoader).install(app)
            }
        }
        installQuietly("widget") {
            if (on("hide_widget_prompt")) {
                WidgetPromptHooks(this, host, context.classLoader).install(context.packageName)
            }
        }
        liveLaunches = ReaderLiveLaunchHooks(this, host, context.classLoader).also { it.install() }
        val nativeHost = object : NativeUiHooks.Host {
            override fun on(key: String): Boolean =
                if (BookmallBusinessConfig.manages(key)) businessOn(key) else host.on(key)
            override fun log(text: String) = host.log(text)
            override fun forceHide(v: View, reason: String) = host.forceHide(v, reason)
            override fun dataChanged() = host.dataChanged()
            override fun tabletLayout(): Boolean = host.tabletLayout()
            override fun mineRoot(root: View) = host.mineRoot(root)
            override fun pageShown(name: String?) = host.pageShown(name)
        }
        val featureHooks = FeatureHooks(this, nativeHost, context.classLoader).also { it.install() }
        features = featureHooks
        val nativeUi = NativeUiHooks(this, nativeHost, context.classLoader)
        nativeUi.countSink = NativeUiHooks.CountSink { data -> featureHooks.recordCount(data) }
        nativeUi.install()
        installQuietly("kmp-mine-order") {
            KmpMineOrderHooks(this, nativeHost, context.classLoader, appContext).install()
        }
        installQuietly("kmp-mine-square-glass") {
            KmpMineSquareGlass(this, context.classLoader).install()
        }
        if (on("local_vip")) installVip(context.classLoader)
        logMessage("Pulp loaded for $resolvedPkg code=$versionCode")
    }

    /**
     * 读取开关：LSPosed 远程偏好是主通道，只有在它拿不到任何一项时
     * 才依次尝试 embedded mirror / provider / 有序广播 / 共享文件。
     */
    private fun loadSettings(context: Context) {
        val remote = HashMap<String, Boolean>()
        try {
            val prefs = getRemotePreferences(Rules.PREFS)
            if (prefs != null) {
                for ((key, v) in prefs.all) {
                    if (!PrivacyRules.settingKey(key)) continue
                    if (v is Boolean) remote[key] = v
                    else if (v is Int && Rules.isIntKey(key)) ints[key] = SettingsKeys.clamp(key, v)
                }
            }
        } catch (error: Throwable) {
            logMessage("Remote preferences unavailable: ${PrivacyRules.errorType(error)}")
        }
        if (remote.isNotEmpty()) {
            SettingsKeys.migrate(remote)
            flags.putAll(remote)
            return
        }
        try {
            val mirror = context.getSharedPreferences(SettingsApp.EMBEDDED_MIRROR, Context.MODE_PRIVATE)
            if (mirror != null) {
                val localFlags = HashMap<String, Boolean>()
                val localInts = HashMap<String, Int>()
                for ((key, v) in mirror.all) {
                    if (!PrivacyRules.settingKey(key)) continue
                    if (v is Boolean) localFlags[key] = v
                    else if (v is Int && Rules.isIntKey(key)) localInts[key] = SettingsKeys.clamp(key, v)
                }
                if (SettingsKeys.hasUserConfig(localFlags)) {
                    SettingsKeys.migrate(localFlags)
                    flags.putAll(localFlags)
                    ints.putAll(localInts)
                    logMessage("Settings loaded from NPatch embedded mirror: ${localFlags.size} + ${localInts.size} params")
                    return
                }
            }
        } catch (error: Throwable) {
            logMessage("Embedded mirror unavailable: ${PrivacyRules.errorType(error)}")
        }
        var source: String? = null
        val fallback = HashMap<String, Boolean>()
        ints.clear()
        val fromProvider = callProvider(context)
        SettingsKeys.collect(fromProvider, fallback)
        SettingsKeys.collectInts(fromProvider, ints)
        if (SettingsKeys.hasUserConfig(fallback)) {
            source = "provider"
        } else {
            fallback.clear()
            ints.clear()
            val fromBroadcast = requestByBroadcast(context)
            SettingsKeys.collect(fromBroadcast, fallback)
            SettingsKeys.collectInts(fromBroadcast, ints)
            if (SettingsKeys.hasUserConfig(fallback)) source = "broadcast"
        }
        if (source == null) {
            fallback.clear()
            ints.clear()
            val file = EmbeddedPrefs.read(ints)
            if (file != null) fallback.putAll(file)
            if (SettingsKeys.hasUserConfig(fallback)) source = "shared file"
        }
        if (source == null) {
            logMessage("No settings source available; using defaults.")
            return
        }
        SettingsKeys.migrate(fallback)
        flags.putAll(fallback)
        EmbeddedPrefs.writeHost(fallback, ints)
        logMessage("Settings loaded from $source fallback: ${fallback.size} + ${ints.size} params")
    }

    private fun callProvider(context: Context): Bundle? = try {
        context.contentResolver.call(
            Uri.parse("content://${SettingsProvider.AUTHORITY}"),
            SettingsProvider.METHOD, null, null
        )
    } catch (error: Throwable) {
        logMessage("Settings provider unavailable: ${PrivacyRules.errorType(error)}")
        null
    }

    private fun requestByBroadcast(context: Context): Bundle? {
        var thread: HandlerThread? = null
        return try {
            thread = HandlerThread("FanqieSettings").also { it.start() }
            val scheduler = Handler(thread.looper)
            val done = CountDownLatch(1)
            val answer = AtomicReference<Bundle?>()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    answer.set(getResultExtras(false))
                    done.countDown()
                }
            }
            val request = Intent(SettingsResponder.ACTION).apply {
                setPackage(Rules.PACKAGE)
                setClassName(Rules.PACKAGE, SettingsResponder::class.java.name)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
            }
            if (Build.VERSION.SDK_INT >= 34) {
                val options = BroadcastOptions.makeBasic()
                    .setShareIdentityEnabled(true)
                    .toBundle()
                context.sendOrderedBroadcast(request, null, options, receiver, scheduler, Activity.RESULT_OK, null, null)
            } else {
                context.sendOrderedBroadcast(request, null, receiver, scheduler, Activity.RESULT_OK, null, null)
            }
            try {
                done.await(1200, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            answer.get()
        } catch (error: Throwable) {
            logMessage("Settings broadcast skipped: ${PrivacyRules.errorType(error)}")
            null
        } finally {
            thread?.quitSafely()
        }
    }

    private fun businessOn(key: String): Boolean = businessConfig.value(key) ?: on(key)
    private fun on(key: String): Boolean = flags[key] ?: Rules.defaultOn(key)
    private fun intValue(key: String): Int = ints[key] ?: Rules.intDefault(key)

    private fun logMessage(message: String) {
        AsyncLog.log(this, Log.INFO, "FanqieCustomizer", message)
    }

    private fun logOnce(message: String) {
        if (on("debug") && logged.size < 1024 && logged.add(message)) logMessage(message)
    }

    private fun recordCatalogLog(text: String?) {
        val ctx = appContext ?: return
        if (text == null) return
        when {
            text.startsWith("Native card removed: ") || text.startsWith("Native menu removed: ") || text.startsWith("Native submenu removed: ") -> {
                val kind = text.substring(text.indexOf(": ") + 2).trim()
                val tablet = TabletRules.layout(ctx.resources.configuration.smallestScreenWidthDp)
                Rules.menuKey(tablet, null, kind)?.let { ControlCatalog.reportHit(ctx, it) }
            }
            text.startsWith("Native bookmall channels filtered:") -> {
                for (key in Rules.CHANNEL_KEYS) if (on(key)) ControlCatalog.reportHit(ctx, key)
            }
            text.startsWith("Bottom navigation visibility applied") -> {
                ControlCatalog.reportHit(ctx, BAR)
                for (key in Rules.TAB_KEYS) if (on(key)) ControlCatalog.reportHit(ctx, key)
            }
            text.startsWith("Mine game entrance removed") -> ControlCatalog.reportHit(ctx, "mine_game")
            text.startsWith("Sidebar frequent games area suppressed") -> ControlCatalog.reportHit(ctx, "hide_frequent_games")
            text.startsWith("Blocked pendant:") -> ControlCatalog.reportHit(ctx, "hide_welfare_float")
            text.startsWith("Splash ad hooks registered:") -> ControlCatalog.reportHit(ctx, "com.dragon.read.pages.splash.AttributionManager")
            text.contains("ReaderAdManager") -> ControlCatalog.reportHit(ctx, "com.dragon.read.reader.ad.ReaderAdManager")
            text.contains("PopProxy") -> ControlCatalog.reportHit(ctx, "com.dragon.read.pop.PopProxy")
        }
    }

    private fun installVip(loader: ClassLoader) {
        try {
            val cls = HostSymbols.type("com.dragon.read.component.biz.impl.NsVipImpl", loader)
            for (name in arrayOf("isAnyVip", "isVip", "isSpecificVipOrHigher")) {
                for (method in cls.declaredMethods) {
                    if (HostSymbols.matches(method, name) && method.returnType == Boolean::class.javaPrimitiveType) {
                        hook(method).intercept {
                            logOnce("Local VIP: ${method.name}")
                            true
                        }
                    }
                }
            }
        } catch (error: Throwable) {
            logMessage("VIP hooks unavailable: ${PrivacyRules.errorType(error)}")
        }
    }

    private fun ruleFor(cls: Class<*>): String? {
        if (classRules.containsKey(cls)) return classRules[cls]
        var rule: String? = null
        var c: Class<*>? = cls
        while (c != null && View::class.java.isAssignableFrom(c)) {
            rule = Rules.viewRule(HostSymbols.canonical(c.name))
            if (rule != null) break
            c = c.superclass
        }
        classRules[cls] = rule
        return rule
    }

    private fun hide(view: View, reason: String) {
        ControlCatalog.reportHit(appContext, if (reason == "native income card") "hide_income" else reason)
        if (view.visibility != View.GONE) {
            if (!originalVisibility.containsKey(view)) originalVisibility[view] = view.visibility
            view.visibility = View.GONE
            logOnce("Hidden $reason: ${view.javaClass.name}")
        }
    }

    private fun applyBar(bar: View) {
        ControlCatalog.reportHit(appContext, BAR)
        bottomNavigation?.apply(bar)
    }

    private fun installReadingPreview(loader: ClassLoader) {
        if (!on("mine_urge_update") && !on("pad_urge_update")) return
        try {
            val panel = Class.forName(
                "com.dragon.read.component.biz.impl.mine.highfreq.TrebleDetailInfoLayout", false, loader
            )
            if (!ViewGroup::class.java.isAssignableFrom(panel)) return
            val listener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                if (view.visibility != View.VISIBLE) return@OnLayoutChangeListener
                val tablet = TabletRules.layout(view.resources.configuration.smallestScreenWidthDp)
                val key = Rules.menuKey(tablet, null, "MY_URGE_UPDATE")
                if (key != null && businessOn(key) && hasContinueReading(view)) hide(view, key)
            }
            for (ctor in panel.declaredConstructors) {
                hook(ctor).intercept { chain ->
                    val result = chain.proceed()
                    (chain.thisObject as View).addOnLayoutChangeListener(listener)
                    result
                }
            }
        } catch (_: ClassNotFoundException) {
            // Older editions may not include the quick-access panel.
        }
    }

    private fun contextualRule(view: View, checkPost: Boolean, checkIncome: Boolean): String? {
        forcedHidden[view]?.let { return it }
        if (checkPost) {
            val cls = HostSymbols.canonical(view.javaClass.name)
            if (cls == "dd5.o" || cls == "com.dragon.read.editor.CollapsingPublishLayout" ||
                cls == "com.dragon.read.social.ui.PublishButton" ||
                cls == "com.dragon.community.common.ui.contentpublish.PublishButton"
            ) return "hide_post_float"
            if (view is TextView && "发帖子".contentEquals(view.text)) {
                val pos = IntArray(2)
                view.getLocationOnScreen(pos)
                val dm = view.resources.displayMetrics
                if (pos[0] > dm.widthPixels / 2 && pos[1] > dm.heightPixels / 2) {
                    var owner: View = view
                    for (i in 0 until 3) {
                        val parent = owner.parent
                        if (parent !is View || owner.isClickable) break
                        if (parent.width > dm.widthPixels / 2 || parent.height > dm.heightPixels / 3) break
                        owner = parent
                    }
                    if (owner.isClickable) {
                        forcedHidden[owner] = "post shortcut"
                        hide(owner, "post shortcut")
                    }
                    return "hide_post_float"
                }
            }
        }
        if (checkIncome && inMine(view)) {
            val entry = if (view.id == View.NO_ID) null else resourceEntry(view)
            // The native My page also has a separate dynamic coin/income entry outside POLARIS.
            if (entry == "c4t") return "hide_income"
        }
        return null
    }

    private fun resourceEntry(view: View): String? {
        val id = view.id
        if (id == View.NO_ID || id == 0) return null
        val res = view.resources
        val cache = resourceNames.computeIfAbsent(res) { HashMap() }
        if (cache.containsKey(id)) return cache[id]
        val entry = try {
            HostSymbols.canonicalResource(res.getResourceEntryName(id))
        } catch (_: Throwable) {
            null
        }
        if (cache.size < 4096) cache[id] = entry
        return entry
    }

    private fun inMine(view: View): Boolean {
        if (mineRoots.isEmpty()) return false
        var current: View? = view
        while (current != null) {
            if (mineRoots.contains(current)) return true
            current = current.parent as? View
        }
        return false
    }

    private inner class Controller(val activity: Activity) : ViewTreeObserver.OnGlobalLayoutListener, Runnable {
        val root: View = activity.window.decorView
        val handler: Handler = mainHandler
        val queue = ArrayDeque<View>(128)
        val mineQueue = ArrayDeque<Boolean>(128)
        var countBadge: TextView? = null
        var offline: OfflinePanel? = null
        var active = false
        var queued = false
        var last = 0L
        var resumedAt = 0L
        var diagnosed = false

        fun start() {
            if (active) return
            active = true
            diagnosed = false
            resumedAt = SystemClock.uptimeMillis()
            root.viewTreeObserver.addOnGlobalLayoutListener(this)
            schedule()
        }

        fun stop() {
            offline?.pause()
            active = false
            handler.removeCallbacks(this)
            queued = false
            if (root.viewTreeObserver.isAlive) root.viewTreeObserver.removeOnGlobalLayoutListener(this)
        }

        override fun onGlobalLayout() {
            schedule()
        }

        fun schedule(minDelayMs: Long = 600L) {
            if (!active || queued) return
            queued = true
            handler.postDelayed(this, maxOf(100L, minDelayMs - (SystemClock.uptimeMillis() - last)))
        }

        override fun run() {
            queued = false
            if (!active) return
            if (ScrollWorkGate.busy(root)) {
                schedule()
                return
            }
            last = SystemClock.uptimeMillis()
            try {
                books?.decorate(activity)
                if (offline != null && (!on("enabled") || !on("book_download"))) {
                    offline!!.detach()
                    offline = null
                }
                if (!on("enabled")) return
                val activityName = activity.javaClass.name
                if (on("book_download") && HostSymbols.books() != null && BookRules.isReaderPage(activityName)) {
                    if (offline == null) offline = OfflinePanel(activity, books!!)
                    offline!!.attach()
                }
                updateCounts()
                if (on("debug") && !diagnosed && SystemClock.uptimeMillis() - resumedAt >= 6000) {
                    diagnosed = true
                    diagnoseFloatingViews()
                }
                val checkPost = activityName == "com.dragon.read.pages.main.MainFragmentActivity" && on("hide_post_float")
                val checkIncome = on("hide_income") && mineRoots.isNotEmpty()
                val hasBooks = books != null
                queue.clear()
                mineQueue.clear()
                queue.add(root)
                mineQueue.add(checkIncome && mineRoots.contains(root))
                var visited = 0
                try {
                    while (queue.isNotEmpty() && visited++ < 5000) {
                        val v = queue.removeFirst()
                        val underMine = mineQueue.removeFirst()
                        val vc = v.javaClass
                        val rule = ruleFor(vc)
                        if (rule != null && on(rule)) {
                            hide(v, rule)
                            continue
                        }
                        val contextual = contextualRule(v, checkPost, underMine)
                        if (contextual != null) {
                            hide(v, contextual)
                            continue
                        }
                        val name = vc.name
                        if (name == BAR) applyBar(v)
                        if (hasBooks && name == "com.dragon.read.component.biz.impl.bookshelf.feed.BSFeedTitleHeaderView") {
                            books!!.unfold(v)
                        }
                        if (v is ViewGroup && v.visibility != View.GONE) {
                            for (i in 0 until v.childCount) {
                                val child = v.getChildAt(i)
                                queue.addLast(child)
                                mineQueue.addLast(underMine || (checkIncome && mineRoots.contains(child)))
                            }
                        }
                    }
                } finally {
                    queue.clear()
                    mineQueue.clear()
                }
            } catch (e: Throwable) {
                logOnce("UI adaptation failed: ${PrivacyRules.errorType(e)}")
            }
            if (active && (on("debug") || on("hide_welfare_float") || on("hide_post_float") || on("auto_expand_shelf")) &&
                SystemClock.uptimeMillis() - resumedAt < 15000
            ) schedule()
        }

        fun diagnoseFloatingViews() {
            logOnce("Visible activity: ${activity.javaClass.name}")
            if (activity.javaClass.name != "com.dragon.read.pages.main.MainFragmentActivity") return
            val pending = ArrayDeque<View>()
            pending.add(root)
            var seen = 0
            var reported = 0
            val dm = root.resources.displayMetrics
            val screenWidth = dm.widthPixels
            val density = dm.density
            val xy = IntArray(2)
            while (pending.isNotEmpty() && seen++ < 5000 && reported < 80) {
                val view = pending.removeFirst()
                if (view.visibility != View.VISIBLE || !view.isShown) continue
                view.getLocationOnScreen(xy)
                val image = view is ImageView || view.javaClass.name.contains("Drawee")
                val edge = xy[0] < screenWidth / 3 || xy[0] + view.width > screenWidth * 2 / 3
                if ((view.isClickable || image) && view.width > 0 && view.height > 0 &&
                    view.width < density * 240 && view.height < density * 240 && edge
                ) {
                    val parentName = view.parent?.javaClass?.name ?: "none"
                    logOnce("Float candidate: ${view.javaClass.name} id=${resourceEntry(view)} parent=$parentName size=${view.width}x${view.height}")
                    reported++
                }
                if (view is ViewGroup) {
                    for (i in 0 until view.childCount) pending.add(view.getChildAt(i))
                }
            }
        }

        fun updateCounts() {
            val feat = features ?: return
            if (!on("raw_read_counts") || activity.javaClass.name != "com.dragon.read.reader.detail.BookDetailActivity") return
            val id = activity.intent.getStringExtra("bookId") ?: return
            val message = feat.countFor(id)
                ?: "接口原始阅读数据\nread_count: 未提供\nread_count_all: 未提供\n等待该书接口返回；不代表阅读人数为零"
            val content = activity.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
            var badge = countBadge
            if (badge == null) {
                badge = TextView(activity).apply {
                    textSize = 11f
                    setTextColor(Color.WHITE)
                    setBackgroundColor(0xcc263238.toInt())
                    val pad = (8 * activity.resources.displayMetrics.density).roundToInt()
                    setPadding(pad, pad, pad, pad)
                    val params = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP or Gravity.END
                    ).apply {
                        topMargin = pad * 8
                        rightMargin = pad
                    }
                    content.addView(this, params)
                }
                countBadge = badge
            }
            if (message != badge.tag) {
                badge.tag = message
                badge.setOnClickListener {
                    AlertDialog.Builder(activity).setMessage(message).setPositiveButton("关闭", null).show()
                }
            }
            val parts = message.split('\n')
            if (parts.size < 3) return
            val shortText = "${parts[1]}\n${parts[2]}\n接口数据 · 点此查看口径"
            if (!shortText.contentEquals(badge.text)) badge.text = shortText
        }
    }

    private inner class Lifecycle : Application.ActivityLifecycleCallbacks {
        val controllers = IdentityHashMap<Activity, Controller>()
        @Volatile var resumedActivity: Activity? = null
        var lastForegroundClass: String? = null
        var readerPausedAt = -1L

        override fun onActivityResumed(a: Activity) {
            ShelfPanel.check(a)
            resumedActivity = a
            val clsName = a.javaClass.name
            lastForegroundClass = clsName
            readerPausedAt = -1
            if (clsName == "com.dragon.read.pages.splash.SplashActivity" ||
                clsName == "com.dragon.read.ad.openingscreenad.OpeningScreenADActivity"
            ) {
                ControlCatalog.reportHit(appContext, clsName)
            }
            if (a.isFinishing) return
            val c = controllers.getOrPut(a) { Controller(a) }
            c.start()
        }

        override fun onActivityPaused(a: Activity) {
            if (resumedActivity === a) {
                if (BookRules.isReaderPage(a.javaClass.name)) readerPausedAt = SystemClock.uptimeMillis()
                resumedActivity = null
            }
            controllers[a]?.stop()
        }

        override fun onActivityDestroyed(a: Activity) {
            if (resumedActivity === a) resumedActivity = null
            controllers.remove(a)?.stop()
            books?.release(a)
        }

        override fun onActivityCreated(a: Activity, b: Bundle?) {
            liveLaunches?.created(a, lastForegroundClass, if (readerPausedAt < 0) -1 else SystemClock.uptimeMillis() - readerPausedAt)
        }

        override fun onActivityStarted(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
    }

    companion object {
        private const val BAR = "com.dragon.read.widget.BottomTabBarLayout"

        // Runtime fallback adapter probes arbitrary host resource names from older APKs.
        @SuppressLint("DiscouragedApi")
        private fun hasAnyResource(context: Context?, pkg: String, name: String?): Boolean {
            if (context == null || name.isNullOrEmpty()) return false
            try {
                val res = context.resources ?: return false
                for (type in arrayOf("id", "drawable", "layout", "color", "dimen", "string")) {
                    if (res.getIdentifier(name, type, pkg) != 0) return true
                }
            } catch (_: Throwable) {
            }
            return false
        }

        // The shortcut panel may also display other suggestions. Only collapse a reading preview.
        private fun hasContinueReading(view: View): Boolean {
            if (view is TextView) return "继续阅读".contentEquals(view.text)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i)
                    if (child.visibility == View.VISIBLE && hasContinueReading(child)) return true
                }
            }
            return false
        }
    }
}
