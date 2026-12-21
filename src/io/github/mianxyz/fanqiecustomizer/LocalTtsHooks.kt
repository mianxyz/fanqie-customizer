package io.github.mianxyz.fanqiecustomizer

import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap

/**
 * Enables Fanqie's built-in local-book online TTS tone pipeline and unblocks
 * local-book subtitle display by:
 * 1) enabling local-book AI/server voice config flags and online tone lookup,
 * 2) clearing local-book subtitle UI gates for online tones (while showing
 *    offline-tone unsupported state cleanly when switching to an offline voice),
 * 3) supplying local chapter paragraphs as HTML for AndroidSubtitleDataSource.b
 *    (avoiding ChapterOriginalContentHelper's -4007 remote rejection),
 * 4) marking local-book AudioSync requests as localBook across KMP and legacy
 *    entry points (so AudioSyncReaderCacheMgr sends local_book_tts instead of
 *    tts/PARAM_INVALID) and replacing permanent session blacklisting on local
 *    books with exponential retry backoff, and
 * 5) falling back to the cached full-chapter timepoint at the current playback
 *    position when streaming TTS returns an empty or 0..0 sentence entry.
 */
internal class LocalTtsHooks(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader?
) {
    private var loggedCount = 0
    private data class RetryState(val attempts: Int, val retryAtMs: Long)
    private val legacyRetryMap = ConcurrentHashMap<String, RetryState>()
    private val kmpRetryMap = ConcurrentHashMap<String, RetryState>()

    fun install() {
        val ab = hookAbConfigs()
        val sync = hookLocalBookSyncHelper()
        val gates = hookSubtitleGates()
        val ds = hookSubtitleDataSource()
        val audioSync = hookAudioSyncLocalRequests()
        val hits = ab + sync + gates + ds + audioSync
        host.log("LocalTtsHooks registered: $hits (ab=$ab sync=$sync gates=$gates ds=$ds audioSync=$audioSync)")
    }

    private fun active(): Boolean = host.on("enabled") && host.on(KEY_SETTING)

    private fun trace(message: String) {
        if (loggedCount < 120) {
            loggedCount++
            host.log("LocalTts: $message")
        }
    }

    private fun loadClass(name: String): Class<*>? = try {
        Class.forName(name, false, loader)
    } catch (_: Throwable) {
        null
    }

    private fun hookAbConfigs(): Int {
        var count = 0
        val offlineCls = loadClass(LOCAL_BOOK_OFFLINE_TTS)
        val serverVoiceCls = loadClass(LOCAL_BOOK_SERVER_VOICE_CONFIG)
        if (serverVoiceCls != null && active()) {
            setStaticBoolField(serverVoiceCls, "b", true)
        }
        val ssConfigCls = loadClass(SS_CONFIG_MGR) ?: return count
        for (method in ssConfigCls.declaredMethods) {
            if (method.name != "getABValue" || !Modifier.isStatic(method.modifiers)) continue
            val params = method.parameterTypes
            if (params.size < 2 || params[0] != String::class.java) continue
            try {
                module.hook(method).intercept { chain ->
                    val key = chain.getArg(0) as? String
                    if (key != KEY_OFFLINE_TTS && key != KEY_SERVER_VOICE) {
                        return@intercept chain.proceed()
                    }
                    val result = chain.proceed()
                    if (!active()) return@intercept result
                    when (key) {
                        KEY_OFFLINE_TTS -> {
                            val target = result ?: offlineCls?.getDeclaredConstructor()?.newInstance()
                            if (target != null) {
                                setBoolField(target, "showAiTone", true)
                                setBoolField(target, "showOfflineTone", true)
                                trace("override $KEY_OFFLINE_TTS showAiTone=true")
                                return@intercept target
                            }
                        }
                        KEY_SERVER_VOICE -> {
                            val target = result ?: serverVoiceCls?.getDeclaredConstructor()?.newInstance()
                            if (target != null) {
                                setBoolField(target, "isEnable", true)
                                setStaticBoolField(serverVoiceCls, "b", true)
                                trace("override $KEY_SERVER_VOICE isEnable=true b=true")
                                return@intercept target
                            }
                        }
                    }
                    result
                }
                count++
            } catch (e: Throwable) {
                trace("hook getABValue failed: ${PrivacyRules.errorType(e)}")
            }
        }
        return count
    }

    private fun hookLocalBookSyncHelper(): Int {
        var candidate: Class<*>? = null
        for (name in LOCAL_BOOK_SYNC_CANDIDATES) {
            val cls = loadClass(name) ?: continue
            val isExpected = cls.declaredFields.any { f ->
                Modifier.isStatic(f.modifiers) && f.type == String::class.java &&
                    runCatching { f.isAccessible = true; f.get(null) == "LocalBookSyncHelper" }.getOrDefault(false)
            }
            if (isExpected) {
                candidate = cls
                break
            }
        }
        if (candidate == null) {
            host.log("LocalTts: LocalBookSyncHelper not found")
            return 0
        }
        var count = 0
        for (method in candidate.declaredMethods) {
            if (!Modifier.isStatic(method.modifiers)) continue
            if (method.name == "c" &&
                method.parameterTypes.size == 1 &&
                method.parameterTypes[0] == String::class.java &&
                method.returnType == Boolean::class.javaPrimitiveType
            ) {
                try {
                    module.hook(method).intercept { chain ->
                        if (!active()) return@intercept chain.proceed()
                        trace("isLocalBookAllowOnlineTone -> true")
                        java.lang.Boolean.TRUE
                    }
                    count++
                } catch (e: Throwable) {
                    trace("hook ${candidate.name}.c failed: ${PrivacyRules.errorType(e)}")
                }
            }
        }
        return count
    }

    private fun hookSubtitleGates(): Int {
        var count = 0
        // CommonSubtitleProvider.d(bookId, chapterId, toneId, isAudio, isLocal, expectVersion, notSupport, isOfflineTone)
        count += hookClearIsLocalBySig(COMMON_SUBTITLE_PROVIDER, SUBTITLE_PROVIDER_SIG, 4, 7)
        // KmpSubtitleListProvider.i/j(bookId, chapterId, toneId, isAudio, isLocal, expectVersion, notSupport, isOfflineTone)
        count += hookClearIsLocalBySig(KMP_SUBTITLE_PROVIDER, SUBTITLE_PROVIDER_SIG, 4, 7)
        // AudioMultiLineTtsSubtitleViewModel.e3/b3/G2/F2/C3/D3(notSupport, toneId, notSupport2, chapterId, isLocal, bookId)
        count += hookClearIsLocalBySig(MULTI_LINE_SUBTITLE_VM, MULTI_LINE_VM_SIG, 4, -1)

        // header.p0 / header.l0: static (self, isLocal, notSupport, mask) -> ...$d, and single instance ()Z method
        val p0Cls = resolveHeaderHelper()
        if (p0Cls != null) {
            var zMethod: Method? = null
            for (method in p0Cls.declaredMethods) {
                if (Modifier.isStatic(method.modifiers) &&
                    method.parameterTypes.size == 4 &&
                    method.parameterTypes[0] == p0Cls &&
                    method.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                    method.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                    method.parameterTypes[3] == Int::class.javaPrimitiveType &&
                    method.returnType.name.endsWith("\$d")
                ) {
                    zMethod = method
                    try {
                        module.hook(method).intercept { chain ->
                            if (!active()) return@intercept chain.proceed()
                            val p0 = chain.getArg(0)
                            val notSupport = chain.getArg(2) as Boolean
                            val mask = chain.getArg(3) as Int
                            val newMask = mask and 1.inv()
                            val args = arrayOf<Any?>(
                                p0,
                                java.lang.Boolean.FALSE,
                                java.lang.Boolean.valueOf(notSupport),
                                Integer.valueOf(newMask)
                            )
                            chain.proceed(args)
                        }
                        count++
                    } catch (e: Throwable) {
                        trace("hook ${p0Cls.simpleName}.${method.name} failed: ${PrivacyRules.errorType(e)}")
                    }
                }
            }
            val boolMethods = p0Cls.declaredMethods.filter {
                !Modifier.isStatic(it.modifiers) &&
                    it.parameterTypes.isEmpty() &&
                    it.returnType == Boolean::class.javaPrimitiveType
            }
            if (boolMethods.size == 1) {
                val method = boolMethods[0]
                val resolvedZ = zMethod
                try {
                    module.hook(method).intercept { chain ->
                        val orig = chain.proceed() as? Boolean ?: false
                        if (!active() || orig || resolvedZ == null) return@intercept java.lang.Boolean.valueOf(orig)
                        val p0 = chain.thisObject ?: return@intercept java.lang.Boolean.FALSE
                        val unsupported = try {
                            resolvedZ.invoke(null, p0, false, false, 6)
                        } catch (_: Throwable) {
                            return@intercept java.lang.Boolean.FALSE
                        }
                        java.lang.Boolean.valueOf(unsupported == null)
                    }
                    count++
                } catch (e: Throwable) {
                    trace("hook ${p0Cls.simpleName}.${method.name} failed: ${PrivacyRules.errorType(e)}")
                }
            }
        }

        // PlayerSubtitlePanelCardViewModel$1$a.emit(z1, cont) — present on CN 7.4.5+; optional on older/GP builds.
        val panelEmitCls = loadClass(PANEL_SUBTITLE_EMIT)
        if (panelEmitCls != null) {
            for (method in panelEmitCls.declaredMethods) {
                if (method.name == "emit" && method.parameterTypes.size == 2) {
                    try {
                        module.hook(method).intercept { chain ->
                            if (!active()) return@intercept chain.proceed()
                            val state = chain.getArg(0)
                            val header = if (state != null) getFieldValue(state, "a") else null
                            if (header != null && getBoolField(header, "m")) {
                                setBoolField(header, "m", false)
                            }
                            val toneId = extractToneId(state)
                            val isOffline = toneId >= 0L && isOfflineTone(toneId)
                            val result = chain.proceed()
                            if (isOffline) {
                                val vm = chain.thisObject?.let { getFieldValue(it, "a") }
                                if (vm != null) {
                                    applyOfflineSubtitleState(vm)
                                }
                                trace("panel.emit offline tone=$toneId -> cleared subtitle state")
                            }
                            result
                        }
                        count++
                    } catch (e: Throwable) {
                        trace("hook panelSubtitle emit failed: ${PrivacyRules.errorType(e)}")
                    }
                }
            }
        }
        return count
    }

    private fun resolveHeaderHelper(): Class<*>? {
        for (name in HEADER_HELPER_CANDIDATES) {
            val cls = loadClass(name) ?: continue
            val hasStatic = cls.declaredMethods.any { m ->
                Modifier.isStatic(m.modifiers) &&
                    m.parameterTypes.size == 4 &&
                    m.parameterTypes[0] == cls &&
                    m.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                    m.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                    m.parameterTypes[3] == Int::class.javaPrimitiveType &&
                    m.returnType.name.endsWith("\$d")
            }
            if (hasStatic) return cls
        }
        return null
    }

    private fun hookClearIsLocalBySig(
        className: String,
        signature: Array<Class<*>>,
        isLocalIndex: Int,
        isOfflineIndex: Int
    ): Int {
        val cls = loadClass(className) ?: return 0
        var count = 0
        for (method in cls.declaredMethods) {
            if (Modifier.isStatic(method.modifiers)) continue
            val params = method.parameterTypes
            if (params.size != signature.size) continue
            if (!params.indices.all { params[it] == signature[it] }) continue
            val methodName = method.name
            try {
                module.hook(method).intercept { chain ->
                    if (!active()) return@intercept chain.proceed()
                    val isLocal = chain.getArg(isLocalIndex) as Boolean
                    val isOffline = isOfflineIndex >= 0 && (chain.getArg(isOfflineIndex) as? Boolean == true)
                    if (isLocal && !isOffline) {
                        val args = chain.args.toTypedArray()
                        args[isLocalIndex] = java.lang.Boolean.FALSE
                        trace("$className.$methodName cleared isLocal")
                        return@intercept chain.proceed(args)
                    }
                    chain.proceed()
                }
                count++
            } catch (e: Throwable) {
                trace("hook $className.$methodName failed: ${PrivacyRules.errorType(e)}")
            }
        }
        return count
    }

    private fun hookSubtitleDataSource(): Int {
        val cls = loadClass(SUBTITLE_DATA_SOURCE) ?: return 0
        var count = 0
        for (method in cls.declaredMethods) {
            val params = method.parameterTypes
            // Supports both CN 7.4.5+ b(bookId, chapterId, expectVersion, cont, isAudio)
            // and CN 7.3.9-7.4.3 / GP 7.3.9-7.4.3 c(bookId, chapterId, isAudio, expectVersion, cont).
            val contIndex = when {
                !Modifier.isStatic(method.modifiers) && params.size == 5 &&
                    params[0] == String::class.java &&
                    params[1] == String::class.java &&
                    params[2] == String::class.java &&
                    params[3].name.contains("Continuation") &&
                    params[4] == Boolean::class.javaPrimitiveType -> 3
                !Modifier.isStatic(method.modifiers) && params.size == 5 &&
                    params[0] == String::class.java &&
                    params[1] == String::class.java &&
                    params[2] == Boolean::class.javaPrimitiveType &&
                    params[3] == String::class.java &&
                    params[4].name.contains("Continuation") -> 4
                else -> -1
            }
            if (contIndex >= 0) {
                val methodName = method.name
                try {
                    module.hook(method).intercept { chain ->
                        if (!active()) return@intercept chain.proceed()
                        val bookId = chain.getArg(0) as? String ?: return@intercept chain.proceed()
                        val chapterId = chain.getArg(1) as? String ?: return@intercept chain.proceed()
                        val cont = chain.getArg(contIndex)
                        if (cont != null && cont.javaClass.name.contains("AndroidSubtitleDataSource\$")) {
                            return@intercept chain.proceed()
                        }
                        if (!isLocalPair(bookId, chapterId)) return@intercept chain.proceed()
                        val localM1 = buildLocalChapterM1(bookId, chapterId)
                        if (localM1 != null) {
                            trace("subtitle.$methodName served local chapter paras=${localM1.second}")
                            return@intercept localM1.first
                        }
                        chain.proceed()
                    }
                    count++
                } catch (e: Throwable) {
                    trace("hook subtitle.$methodName failed: ${PrivacyRules.errorType(e)}")
                }
            }
            // e(toneId, bookId, chapterId, expectVersion, isAudio) -> df6.o / o16.d / ...
            // Mark req.e = true so AudioSyncReaderCacheMgr sends local_book_tts & uses host ID mapping.
            if (method.name == "e" && Modifier.isStatic(method.modifiers) &&
                params.size == 5 &&
                params[0] == Long::class.javaPrimitiveType &&
                params[1] == String::class.java &&
                params[2] == String::class.java &&
                params[3] == String::class.java &&
                params[4] == Boolean::class.javaPrimitiveType
            ) {
                try {
                    module.hook(method).intercept { chain ->
                        val req = chain.proceed()
                        if (!active() || req == null) return@intercept req
                        val bookId = chain.getArg(1) as? String ?: return@intercept req
                        val chapterId = chain.getArg(2) as? String ?: return@intercept req
                        if (isLocalPair(bookId, chapterId)) {
                            setBoolField(req, "e", true)
                            trace("subtitle.e marked req.e=true (local_book_tts)")
                        }
                        req
                    }
                    count++
                } catch (e: Throwable) {
                    trace("hook subtitle.e failed: ${PrivacyRules.errorType(e)}")
                }
            }
        }
        return count
    }

    private fun markLocalRequest(req: Any?): Boolean {
        if (req == null) return false
        val isAudio = getBoolField(req, "d")
        if (isAudio) return false
        val bookId = getFieldValue(req, "a") as? String ?: return false
        val chapterId = getFieldValue(req, "b") as? String ?: return false
        if (!isLocalPair(bookId, chapterId)) return false
        if (!getBoolField(req, "e")) {
            setBoolField(req, "e", true)
        }
        return true
    }

    private fun requestKey(req: Any): String? {
        val chapterId = getFieldValue(req, "b") as? String ?: return null
        val toneId = (getFieldValue(req, "c") as? Number)?.toLong() ?: return null
        return "${chapterId}_$toneId"
    }

    private fun recordBackoff(map: ConcurrentHashMap<String, RetryState>, key: String): RetryState {
        val now = android.os.SystemClock.elapsedRealtime()
        return map.compute(key) { _, prev ->
            val attempts = (prev?.attempts ?: 0) + 1
            val shift = (attempts - 1).coerceIn(0, 3)
            val delayMs = (3000L shl shift).coerceAtMost(20_000L)
            RetryState(attempts, now + delayMs)
        }!!
    }

    private fun shouldThrottle(map: ConcurrentHashMap<String, RetryState>, key: String): Boolean {
        val st = map[key] ?: return false
        return android.os.SystemClock.elapsedRealtime() < st.retryAtMs
    }

    private fun hookAudioSyncLocalRequests(): Int {
        var count = 0
        // 1) ReaderTtsSyncServiceImpl.d(df6.o) -> ds3.c
        // Covers PlayerSubtitleController#invokeSyncHighlight and all KMP -> legacy sync calls.
        loadClass(READER_TTS_SYNC_SERVICE_IMPL)?.declaredMethods?.forEach { method ->
            if (method.name == "d" && Modifier.isStatic(method.modifiers) && method.parameterTypes.size == 1) {
                runCatching {
                    module.hook(method).intercept { chain ->
                        if (!active()) return@intercept chain.proceed()
                        val marked = markLocalRequest(chain.getArg(0))
                        val res = chain.proceed()
                        if (marked) {
                            markLocalRequest(res)
                        }
                        res
                    }
                    count++
                }.onFailure { trace("hook ReaderTtsSyncServiceImpl.d failed: ${PrivacyRules.errorType(it)}") }
            }
        }
        // 2) Legacy AudioSyncReaderCacheMgr.c(ds3.c) — covers all native ds3.c callers
        // and falls back to cached full-chapter timepoint if streaming TTS emits null or 0..0.
        val rxObservableCls = loadClass("io.reactivex.Observable")
        val rxFuncCls = loadClass("io.reactivex.functions.Function")
        val rxJustMethod = runCatching { rxObservableCls?.getMethod("just", Any::class.java) }.getOrNull()
        val rxErrorMethod = runCatching { rxObservableCls?.getMethod("error", Throwable::class.java) }.getOrNull()
        val rxMapMethod = runCatching { rxObservableCls?.getMethod("map", rxFuncCls) }.getOrNull()
        val rxResumeMethod = runCatching { rxObservableCls?.getMethod("onErrorResumeNext", rxFuncCls) }.getOrNull()
        loadClass(LEGACY_AUDIO_SYNC_CACHE)?.declaredMethods?.forEach { method ->
            if (method.name == "c" && !Modifier.isStatic(method.modifiers) && method.parameterTypes.size == 1) {
                runCatching {
                    module.hook(method).intercept { chain ->
                        val cVar = chain.getArg(0)
                        val isLocal = active() && markLocalRequest(cVar)
                        val obs = chain.proceed()
                        if (!isLocal || obs == null || cVar == null) return@intercept obs
                        val key = requestKey(cVar) ?: return@intercept obs
                        val self = chain.thisObject ?: return@intercept obs
                        val cached = getCachedChapterModel(self, key) ?: return@intercept obs
                        wrapStreamingFallback(obs, cached, rxFuncCls, rxJustMethod, rxErrorMethod, rxMapMethod, rxResumeMethod)
                    }
                    count++
                }.onFailure { trace("hook legacy AudioSyncReaderCacheMgr.c failed: ${PrivacyRules.errorType(it)}") }
            }
        }
        // 3) Legacy cache.e.call() — defensive local flag + retry backoff gate without mutating host HashSet.
        val ignoreExCls = loadClass("$LEGACY_AUDIO_SYNC_CACHE\$IgnoreException")
        loadClass(LEGACY_CACHE_CALLABLE)?.declaredMethods?.forEach { method ->
            if (method.name == "call" && method.parameterTypes.isEmpty() &&
                method.returnType.name.contains("ObservableSource")
            ) {
                runCatching {
                    module.hook(method).intercept { chain ->
                        if (!active()) return@intercept chain.proceed()
                        val cVar = chain.thisObject?.let { getFieldValue(it, "a") }
                        if (cVar != null && markLocalRequest(cVar)) {
                            val key = requestKey(cVar)
                            if (key != null && shouldThrottle(legacyRetryMap, key)) {
                                if (ignoreExCls != null && rxErrorMethod != null) {
                                    val ex = runCatching { ignoreExCls.getDeclaredConstructor().newInstance() as Throwable }.getOrNull()
                                    if (ex != null) {
                                        return@intercept rxErrorMethod.invoke(null, ex)
                                    }
                                }
                            }
                        }
                        chain.proceed()
                    }
                    count++
                }.onFailure { trace("hook legacy cache.e.call failed: ${PrivacyRules.errorType(it)}") }
            }
        }
        // 4) Legacy cache.e$a.accept(Throwable) — skip permanent session blacklist for local book TTS.
        loadClass("$LEGACY_CACHE_CALLABLE\$a")?.declaredMethods?.forEach { method ->
            if (method.name == "accept" && method.parameterTypes.size == 1) {
                runCatching {
                    module.hook(method).intercept { chain ->
                        if (!active()) return@intercept chain.proceed()
                        val outer = chain.thisObject?.let { getFieldValue(it, "a") }
                        val cVar = outer?.let { getFieldValue(it, "a") }
                        if (cVar != null && (getBoolField(cVar, "e") || markLocalRequest(cVar))) {
                            val key = requestKey(cVar)
                            if (key != null) {
                                val st = recordBackoff(legacyRetryMap, key)
                                trace("legacyRetry key=$key attempts=${st.attempts}")
                            }
                            return@intercept null
                        }
                        chain.proceed()
                    }
                    count++
                }.onFailure { trace("hook legacy cache.e\$a.accept failed: ${PrivacyRules.errorType(it)}") }
            }
        }
        // 5) Legacy cache.e$b.apply(AudioTimePointResponse) — clear retry backoff on SUCCESS.
        loadClass("$LEGACY_CACHE_CALLABLE\$b")?.declaredMethods?.forEach { method ->
            if (method.name == "apply" && method.parameterTypes.size == 1) {
                runCatching {
                    module.hook(method).intercept { chain ->
                        if (active()) {
                            val outer = chain.thisObject?.let { getFieldValue(it, "a") }
                            val cVar = outer?.let { getFieldValue(it, "a") }
                            val resp = chain.getArg(0)
                            val codeStr = resp?.let { getFieldValue(it, "code")?.toString() }
                            if (cVar != null && (codeStr == "SUCCESS" || codeStr == "0")) {
                                requestKey(cVar)?.let { legacyRetryMap.remove(it) }
                            }
                        }
                        chain.proceed()
                    }
                    count++
                }.onFailure { trace("hook legacy cache.e\$b.apply failed: ${PrivacyRules.errorType(it)}") }
            }
        }
        // 6) KMP AudioSyncReaderCacheMgr — match by request/param shape across CN 7.3.9-7.5.1 and GP 7.3.9-7.4.3.
        val kmpCacheCls = loadClass(KMP_AUDIO_SYNC_CACHE)
        kmpCacheCls?.declaredMethods?.forEach { method ->
            val params = method.parameterTypes
            if (params.isEmpty() || !params.last().name.contains("Continuation")) return@forEach
            val first = params[0]
            when {
                !Modifier.isStatic(method.modifiers) && params.size in 2..3 && isKmpSyncRequestType(first) -> {
                    val releaseOnEntry = params.size == 3 && params[1].name.contains("AudioSyncReaderNetworkState") ||
                        (params.size == 2 && method.name == "j")
                    runCatching {
                        module.hook(method).intercept { chain ->
                            if (active()) {
                                val t = chain.getArg(0)
                                val marked = markLocalRequest(t)
                                if (releaseOnEntry && t != null && (marked || getBoolField(t, "e"))) {
                                    requestKey(t)?.let { maybeReleaseKmpBlacklist(kmpCacheCls, it) }
                                }
                            }
                            chain.proceed()
                        }
                        count++
                    }.onFailure { trace("hook KMP cache.${method.name} failed: ${PrivacyRules.errorType(it)}") }
                }
                Modifier.isStatic(method.modifiers) && params.size in 2..3 && first == String::class.java -> {
                    runCatching {
                        module.hook(method).intercept { chain ->
                            if (active()) {
                                (chain.getArg(0) as? String)?.let { kmpRetryMap.remove(it) }
                            }
                            chain.proceed()
                        }
                        count++
                    }.onFailure { trace("hook KMP cache.${method.name} failed: ${PrivacyRules.errorType(it)}") }
                }
            }
        }
        return count
    }

    private fun isKmpSyncRequestType(cls: Class<*>): Boolean {
        if (!cls.name.startsWith("com.dragon.read.kmp.reader.audiosync.")) return false
        return runCatching {
            cls.getDeclaredField("a").type == String::class.java &&
                cls.getDeclaredField("b").type == String::class.java &&
                cls.getDeclaredField("c").type == Long::class.javaPrimitiveType &&
                cls.getDeclaredField("d").type == Boolean::class.javaPrimitiveType &&
                cls.getDeclaredField("e").type == Boolean::class.javaPrimitiveType
        }.getOrDefault(false)
    }

    private fun maybeReleaseKmpBlacklist(kmpCacheCls: Class<*>, key: String) {
        runCatching {
            val mutexField = kmpCacheCls.getDeclaredField("d").apply { isAccessible = true }
            val blkField = kmpCacheCls.getDeclaredField("e").apply { isAccessible = true }
            val mutex = mutexField.get(null) ?: return
            @Suppress("UNCHECKED_CAST")
            val blk = blkField.get(null) as? MutableSet<String> ?: return
            val tryLock = mutex.javaClass.methods.firstOrNull {
                it.name == "tryLock" && it.parameterTypes.size == 1
            } ?: return
            val unlock = mutex.javaClass.methods.firstOrNull {
                it.name == "unlock" && it.parameterTypes.size == 1
            } ?: return
            if (tryLock.invoke(mutex, null as Any?) != true) return
            try {
                if (blk.contains(key)) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    val st = kmpRetryMap[key]
                    if (st == null) {
                        recordBackoff(kmpRetryMap, key)
                    } else if (now >= st.retryAtMs) {
                        blk.remove(key)
                        recordBackoff(kmpRetryMap, key)
                        trace("kmpRetry released key=$key attempts=${st.attempts + 1}")
                    }
                }
            } finally {
                unlock.invoke(mutex, null as Any?)
            }
        }
    }

    private fun extractToneId(state: Any?): Long {
        if (state == null) return -1L
        val m3 = getFieldValue(state, "c") ?: return -1L
        val primary = getFieldValue(m3, "a") as? Long
        if (primary != null) return primary
        return getFieldValue(m3, "b") as? Long ?: -1L
    }

    private fun isOfflineTone(toneId: Long): Boolean {
        return try {
            val apiCls = loadClass(AUDIO_CONFIG_API) ?: return false
            val instance = apiCls.getField("INSTANCE").get(null) ?: return false
            val config = apiCls.getMethod("getOfflineTtsConfig").invoke(instance) ?: return false
            val list = getFieldValue(config, "offlineToneList") as? List<*> ?: return false
            for (item in list) {
                if (item == null) continue
                val id = (getFieldValue(item, "toneId") as? Number)?.toLong() ?: continue
                if (id == toneId) return true
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun applyOfflineSubtitleState(vm: Any) {
        try {
            val stateFlow = getFieldValue(vm, "d") ?: return
            val getVal = stateFlow.javaClass.getMethod("getValue")
            val setVal = stateFlow.javaClass.getMethod("setValue", Any::class.java)
            val cur = getVal.invoke(stateFlow) ?: return
            val iCls = cur.javaClass
            val c1cCls = loadClass(SUBTITLE_C1_C) ?: return
            val c1c = c1cCls.getField("a").get(null) ?: return
            val c1dCls = loadClass(SUBTITLE_C1_D) ?: return
            val actionCls = loadClass(SUBTITLE_CLICK_ACTION) ?: return
            val offlineD = c1dCls.getDeclaredConstructor(String::class.java, actionCls)
                .apply { isAccessible = true }
                .newInstance("离线音色暂不支持字幕", null)
            val ctor = iCls.declaredConstructors.firstOrNull { it.parameterTypes.size == 14 }
                ?.apply { isAccessible = true } ?: return
            val updated = ctor.newInstance(
                getFieldValue(cur, "a"),
                getFieldValue(cur, "b"),
                getFieldValue(cur, "c"),
                getFieldValue(cur, "d"),
                getFieldValue(cur, "e"),
                getFieldValue(cur, "f"),
                getFieldValue(cur, "g"),
                getFieldValue(cur, "h"),
                getFieldValue(cur, "i"),
                getFieldValue(cur, "j"),
                c1c,
                offlineD,
                null,
                null
            )
            setVal.invoke(stateFlow, updated)
            findField(vm.javaClass, "f")?.set(vm, null)
            val ctrl = getFieldValue(vm, "c")
            if (ctrl != null) {
                setBoolField(ctrl, "u", false)
                runCatching { ctrl.javaClass.getMethod("c", String::class.java).invoke(ctrl, "offline tone") }
                getFieldValue(ctrl, "v")?.let { vFlow ->
                    runCatching { vFlow.javaClass.getMethod("setValue", Any::class.java).invoke(vFlow, null) }
                }
                getFieldValue(ctrl, "P")?.let { pFlow ->
                    runCatching { pFlow.javaClass.getMethod("setValue", Any::class.java).invoke(pFlow, c1c) }
                }
            }
        } catch (e: Throwable) {
            trace("applyOfflineSubtitleState failed: ${PrivacyRules.errorType(e)}")
        }
    }

    private fun getCachedChapterModel(cacheMgr: Any, key: String): Any? = runCatching {
        val lru = getFieldValue(cacheMgr, "a") ?: return@runCatching null
        val model = lru.javaClass.getMethod("get", Any::class.java).invoke(lru, key) ?: return@runCatching null
        val list = getFieldValue(model, "audioSyncReaderModelList") as? List<*> ?: return@runCatching null
        if (list.size <= 1) return@runCatching null
        val last = list.lastOrNull() ?: return@runCatching null
        val lastEnd = (getFieldValue(last, "endTime") as? Number)?.toLong() ?: 0L
        if (lastEnd <= 0L) null else model
    }.getOrNull()

    private fun currentPlaybackPosMs(): Int? = runCatching {
        val apiCls = loadClass(NS_AUDIO_MODULE_API) ?: return@runCatching null
        val impl = apiCls.getField("IMPL").get(null) ?: return@runCatching null
        val ctx = apiCls.getMethod("audioCoreContextApi").invoke(impl) ?: return@runCatching null
        val player = runCatching { ctx.javaClass.getMethod("c2").invoke(ctx) }.getOrNull()
            ?: ctx.javaClass.methods.firstOrNull { m ->
                m.parameterTypes.isEmpty() && runCatching {
                    m.returnType.getMethod("getCurrentPosition")
                }.isSuccess
            }?.invoke(ctx)
            ?: return@runCatching null
        (player.javaClass.getMethod("getCurrentPosition").invoke(player) as? Number)?.toInt()
    }.getOrNull()

    private fun buildSingleCachedModel(cached: Any): Any? = runCatching {
        val pos = currentPlaybackPosMs() ?: return@runCatching null
        if (pos < 0) return@runCatching null
        val item = cached.javaClass.getMethod("a", Int::class.javaPrimitiveType).invoke(cached, pos)
            ?: return@runCatching null
        val st = (getFieldValue(item, "startTime") as? Number)?.toLong() ?: 0L
        val et = (getFieldValue(item, "endTime") as? Number)?.toLong() ?: 0L
        if (et <= st) return@runCatching null
        val single = cached.javaClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        @Suppress("UNCHECKED_CAST")
        val list = getFieldValue(single, "audioSyncReaderModelList") as? MutableList<Any> ?: return@runCatching null
        list.add(item)
        single
    }.getOrNull()

    private fun wrapStreamingFallback(
        obs: Any,
        cached: Any,
        rxFuncCls: Class<*>?,
        rxJustMethod: Method?,
        rxErrorMethod: Method?,
        rxMapMethod: Method?,
        rxResumeMethod: Method?
    ): Any {
        if (rxFuncCls == null || rxJustMethod == null || rxErrorMethod == null ||
            rxMapMethod == null || rxResumeMethod == null || loader == null
        ) {
            return obs
        }
        return runCatching {
            val mapFn = Proxy.newProxyInstance(loader, arrayOf(rxFuncCls)) { proxy, method, args ->
                when (method.name) {
                    "equals" -> proxy === args?.getOrNull(0)
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "PulpStreamTimepointGuard"
                    "apply" -> {
                        val model = args?.getOrNull(0) ?: return@newProxyInstance null
                        val list = getFieldValue(model, "audioSyncReaderModelList") as? List<*>
                        if (list != null && list.size == 1) {
                            val item = list[0]
                            val st = (item?.let { getFieldValue(it, "startTime") } as? Number)?.toLong() ?: 0L
                            val et = (item?.let { getFieldValue(it, "endTime") } as? Number)?.toLong() ?: 0L
                            if (et <= st) {
                                buildSingleCachedModel(cached)?.let { return@newProxyInstance it }
                            }
                        }
                        model
                    }
                    else -> null
                }
            }
            val resumeFn = Proxy.newProxyInstance(loader, arrayOf(rxFuncCls)) { proxy, method, args ->
                when (method.name) {
                    "equals" -> proxy === args?.getOrNull(0)
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "PulpStreamErrorFallback"
                    "apply" -> {
                        val th = args?.getOrNull(0) as? Throwable
                        if (th?.message?.contains("流式tts") == true) {
                            buildSingleCachedModel(cached)?.let {
                                return@newProxyInstance rxJustMethod.invoke(null, it)
                            }
                        }
                        rxErrorMethod.invoke(null, th)
                    }
                    else -> null
                }
            }
            val mapped = rxMapMethod.invoke(obs, mapFn) ?: obs
            rxResumeMethod.invoke(mapped, resumeFn) ?: mapped
        }.getOrDefault(obs)
    }

    private fun isLocalPair(bookId: String, chapterId: String): Boolean =
        bookId.toLongOrNull() == null || chapterId.toLongOrNull() == null

    private fun buildLocalChapterM1(bookId: String, chapterId: String): Pair<Any, Int>? {
        return try {
            val serviceCls = loadClass(AUDIO_MODULE_SERVICE) ?: return null
            val impl = serviceCls.getField("IMPL").get(null) ?: return null
            val depend = serviceCls.getMethod("obtainAudioTtsDepend").invoke(impl) ?: return null
            val oMethod = depend.javaClass.getMethod("o", String::class.java, String::class.java)
            val chapter = oMethod.invoke(depend, bookId, chapterId)
            val paraList: List<*>? = if (chapter != null) {
                chapter.javaClass.getMethod("getParagraphList").invoke(chapter) as? List<*>
            } else {
                null
            }
            val paragraphs = if (!paraList.isNullOrEmpty()) {
                paraList
            } else {
                val mMethod = depend.javaClass.getMethod("m", String::class.java)
                val filePath = mMethod.invoke(depend, bookId) as? String
                if (!filePath.isNullOrEmpty()) {
                    val parserCls = resolveLocalBookParser()
                    val cMethod = parserCls?.getMethod("c", String::class.java, String::class.java, String::class.java)
                    cMethod?.invoke(null, bookId, chapterId, filePath) as? List<*>
                } else {
                    null
                }
            }
            if (paragraphs.isNullOrEmpty()) return null
            val html = StringBuilder(paragraphs.size * 64)
            html.append("<article>")
            var count = 0
            for (para in paragraphs) {
                if (para == null) continue
                val text = (getFieldValue(para, "b") as? CharSequence)?.toString() ?: continue
                if (text.isEmpty()) continue
                val pIdx = (getFieldValue(para, "a") as? Number)?.toInt() ?: count
                val isTitle = getFieldValue(para, "c")?.toString()?.contains("TITLE", ignoreCase = true) == true
                val tag = if (isTitle) "h1" else "p"
                html.append('<').append(tag).append(" idx=\"").append(pIdx).append("\">")
                appendEscapedHtml(html, text)
                html.append("</").append(tag).append('>')
                count++
            }
            html.append("</article>")
            if (count == 0) return null
            val m1Cls = resolveSubtitleModelClass() ?: return null
            val ctor = m1Cls.getDeclaredConstructor(
                String::class.java,
                String::class.java,
                String::class.java,
                String::class.java
            ).apply { isAccessible = true }
            ctor.newInstance(bookId, chapterId, html.toString(), "") to count
        } catch (e: Throwable) {
            trace("buildLocalChapterM1 failed: ${PrivacyRules.errorType(e)}")
            null
        }
    }

    private fun appendEscapedHtml(out: StringBuilder, text: String) {
        for (ch in text) {
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                else -> out.append(ch)
            }
        }
    }

    private fun getFieldValue(target: Any, name: String): Any? = findField(target.javaClass, name)?.get(target)

    private fun getBoolField(target: Any, name: String): Boolean = try {
        findField(target.javaClass, name)?.getBoolean(target) ?: false
    } catch (_: Throwable) {
        false
    }

    private fun setBoolField(target: Any, name: String, value: Boolean) {
        try {
            findField(target.javaClass, name)?.setBoolean(target, value)
        } catch (_: Throwable) {}
    }

    private fun setStaticBoolField(cls: Class<*>?, name: String, value: Boolean) {
        if (cls == null) return
        try {
            val f = cls.getDeclaredField(name).apply { isAccessible = true }
            if (Modifier.isStatic(f.modifiers) && f.type == Boolean::class.javaPrimitiveType) {
                f.setBoolean(null, value)
            }
        } catch (_: Throwable) {}
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            try {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                cur = cur.superclass
            }
        }
        return null
    }

    private fun resolveLocalBookParser(): Class<*>? {
        for (name in LOCAL_BOOK_PARSER_CANDIDATES) {
            val cls = loadClass(name) ?: continue
            val ok = runCatching {
                val a = cls.getMethod("a", String::class.java)
                val c = cls.getMethod("c", String::class.java, String::class.java, String::class.java)
                Modifier.isStatic(a.modifiers) &&
                    a.returnType.name == "com.dragon.reader.lib.model.CatalogParseResult" &&
                    Modifier.isStatic(c.modifiers) &&
                    List::class.java.isAssignableFrom(c.returnType)
            }.getOrDefault(false)
            if (ok) return cls
        }
        return null
    }

    private fun resolveSubtitleModelClass(): Class<*>? {
        for (name in SUBTITLE_MODEL_CANDIDATES) {
            val cls = loadClass(name) ?: continue
            val ok = runCatching {
                cls.getDeclaredConstructor(
                    String::class.java,
                    String::class.java,
                    String::class.java,
                    String::class.java
                )
            }.isSuccess
            if (ok) return cls
        }
        return null
    }

    companion object {
        const val KEY_SETTING = "local_book_online_tts"
        private const val SS_CONFIG_MGR = "com.dragon.read.base.ssconfig.SsConfigMgr"
        private const val LOCAL_BOOK_OFFLINE_TTS = "com.dragon.read.component.audio.impl.ui.settings.LocalBookOfflineTts"
        private const val LOCAL_BOOK_SERVER_VOICE_CONFIG = "com.dragon.read.base.ssconfig.template.LocalBookTtsServerVoiceConfig"
        private const val KEY_OFFLINE_TTS = "local_book_offline_tts_v573"
        private const val KEY_SERVER_VOICE = "local_book_tts_server_voice_config_683"
        private const val COMMON_SUBTITLE_PROVIDER = "com.dragon.read.component.audio.impl.ui.page.subtitle.repo.CommonSubtitleProvider"
        private const val KMP_SUBTITLE_PROVIDER = "com.dragon.read.component.audio.impl.ui.page.subtitle.repo.KmpSubtitleListProvider"
        private const val MULTI_LINE_SUBTITLE_VM = "com.dragon.read.component.audio.impl.ui.page.header.AudioMultiLineTtsSubtitleViewModel"
        private const val PANEL_SUBTITLE_EMIT = "com.dragon.read.component.audio.impl.ui.page.container.cards.subtitle.PlayerSubtitlePanelCardViewModel\$1\$a"
        private const val SUBTITLE_DATA_SOURCE = "com.dragon.read.component.audio.impl.ui.overlay.AndroidSubtitleDataSource"
        private const val AUDIO_MODULE_SERVICE = "com.dragon.read.component.audio.service.NsAudioModuleService"
        private const val NS_AUDIO_MODULE_API = "com.dragon.read.component.audio.api.NsAudioModuleApi"
        private const val AUDIO_CONFIG_API = "com.dragon.read.component.audio.impl.api.AudioConfigApi"
        private const val READER_TTS_SYNC_SERVICE_IMPL = "com.dragon.read.kmp.reader.services.ReaderTtsSyncServiceImpl"
        private const val LEGACY_AUDIO_SYNC_CACHE = "com.dragon.read.reader.audiosync.cache.AudioSyncReaderCacheMgr"
        private const val LEGACY_CACHE_CALLABLE = "com.dragon.read.reader.audiosync.cache.e"
        private const val KMP_AUDIO_SYNC_CACHE = "com.dragon.read.kmp.reader.audiosync.AudioSyncReaderCacheMgr"
        private const val SUBTITLE_C1_C = "com.dragon.read.component.audio.impl.ui.page.subtitle.component.c1\$c"
        private const val SUBTITLE_C1_D = "com.dragon.read.component.audio.impl.ui.page.subtitle.component.c1\$d"
        private const val SUBTITLE_CLICK_ACTION = "com.dragon.read.component.audio.impl.ui.page.subtitle.component.PlayerRichSubtitleNotSupportedClickAction"

        private val SUBTITLE_PROVIDER_SIG = arrayOf<Class<*>>(
            String::class.java,
            String::class.java,
            Long::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!,
            String::class.java,
            Boolean::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!
        )
        private val MULTI_LINE_VM_SIG = arrayOf<Class<*>>(
            Boolean::class.javaPrimitiveType!!,
            Long::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!,
            String::class.java,
            Boolean::class.javaPrimitiveType!!,
            String::class.java
        )
        private val LOCAL_BOOK_SYNC_CANDIDATES = arrayOf(
            "fv3.a", "lu3.a", "au3.a", "ss3.a", "wr3.a", "wq3.a", "uq3.a",
            "on3.a", "fn3.a", "dn3.a"
        )
        private val HEADER_HELPER_CANDIDATES = arrayOf(
            "com.dragon.read.component.audio.impl.ui.page.header.p0",
            "com.dragon.read.component.audio.impl.ui.page.header.l0"
        )
        private val SUBTITLE_MODEL_CANDIDATES = arrayOf(
            "com.dragon.read.component.audio.impl.ui.page.subtitle.m1",
            "com.dragon.read.component.audio.impl.ui.page.subtitle.q1",
            "com.dragon.read.component.audio.impl.ui.page.subtitle.j1"
        )
        private val LOCAL_BOOK_PARSER_CANDIDATES = arrayOf(
            "j27.w", "v07.w", "iz6.w", "fw6.w", "ps6.w", "mp6.w", "vo6.w",
            "vm6.w", "jk6.w", "uj6.w"
        )
    }
}
