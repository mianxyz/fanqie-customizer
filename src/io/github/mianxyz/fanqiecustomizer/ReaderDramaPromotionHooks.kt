package io.github.mianxyz.fanqiecustomizer

import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/** Reader-only series promotion boundaries established from the shipped APKs. */
class ReaderDramaPromotionHooks internal constructor(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader?
) {
    private val gates: MutableSet<Method> = ConcurrentHashMap.newKeySet()
    private val events: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun once(text: String) {
        if (events.add(text)) host.log(text)
    }

    fun install() {
        for (simple in arrayOf("ShortSeriesParagraphInsertDependProvider", "ShortSeriesReadGenreCardDependProvider")) {
            val name = PREFIX + simple
            try {
                val type = Class.forName(name, false, loader)
                val factory = type.getDeclaredMethod("createDepend")
                if (factory.returnType.isPrimitive || Modifier.isStatic(factory.modifiers)) continue
                module.hook(factory).intercept { chain ->
                    val result = chain.proceed()
                    if (result != null) {
                        try {
                            bindRequest(name, result.javaClass)
                        } catch (error: Throwable) {
                            host.log("Reader drama request adaptation failed: ${error.javaClass.simpleName}")
                        }
                    }
                    result
                }
                host.log("Reader drama factory observer registered: $name")
            } catch (error: Throwable) {
                host.log("Reader drama factory unavailable: $name ${error.javaClass.simpleName}")
            }
        }
        try {
            val getter = Class.forName(PENDANT, false, loader).getDeclaredMethod("c")
            if (getter.returnType != Boolean::class.javaPrimitiveType || !Modifier.isStatic(getter.modifiers)) {
                throw NoSuchMethodException()
            }
            module.hook(getter).intercept { chain ->
                if (blockPendant(host.on("enabled"), host.on("hide_banner"), host.readerVisible())) {
                    once("Reader series single-ad pendant eligibility suppressed")
                    false
                } else {
                    chain.proceed()
                }
            }
            host.log("Reader series single-ad pendant hook registered")
            deoptimize("com.dragon.read.component.shortvideo.impl.reader.view.AutoPlaySeriesLine", "o1")
            deoptimize("com.dragon.read.component.shortvideo.impl.reader.view.i0", "invoke")
            deoptimize("com.dragon.read.pendant.other.ExperimentConsumeRecordImpl", "k")
            deoptimize("com.dragon.read.pendant.other.OnlineConsumeRecordImpl", "k")
        } catch (error: Throwable) {
            host.log("Reader series pendant hook unavailable: ${error.javaClass.simpleName}")
        }
        deoptimize("com.dragon.read.component.biz.impl.request.GenreCardRequestManager", "c")
    }

    @Throws(Throwable::class)
    private fun bindRequest(factoryName: String, type: Class<*>) {
        if (!promotionFactory(factoryName)) return
        for (candidate in type.declaredMethods) {
            val params = candidate.parameterTypes
            val paramNames = Array(params.size) { params[it].name }
            if (preLayoutSignature(candidate.returnType.name, *paramNames) &&
                !candidate.returnType.isPrimitive && !Modifier.isStatic(candidate.modifiers) && gates.add(candidate)
            ) {
                module.hook(candidate).intercept { chain ->
                    if (blockRequest(host.on("enabled"), host.on("hide_reader_ads"), promotionFactory(factoryName))) {
                        once("Reader drama pre-layout model omitted: ${type.name}")
                        null
                    } else {
                        chain.proceed()
                    }
                }
                host.log("Reader drama pre-layout hook registered: ${type.name}.${candidate.name}")
            }
        }
        val gate = type.getDeclaredMethod(
            "e", String::class.java, Class.forName(SOURCE, false, type.classLoader), Boolean::class.javaPrimitiveType!!
        )
        val args = gate.parameterTypes
        if (!requestSignature(gate.name, gate.returnType.name, args[0].name, args[1].name, args[2].name) ||
            Modifier.isStatic(gate.modifiers) || Modifier.isAbstract(gate.modifiers) || !gates.add(gate)
        ) return
        try {
            module.hook(gate).intercept { chain ->
                if (blockRequest(host.on("enabled"), host.on("hide_reader_ads"), promotionFactory(factoryName))) {
                    once("Reader drama promotion request suppressed: ${type.name}")
                    false
                } else {
                    chain.proceed()
                }
            }
            host.log("Reader drama request hook registered: ${type.name}.e")
        } catch (error: Throwable) {
            gates.remove(gate)
            throw error
        }
    }

    private fun deoptimize(name: String, method: String) {
        try {
            for (value in Class.forName(name, false, loader).declaredMethods) {
                if (method == value.name && !Modifier.isAbstract(value.modifiers) && !Modifier.isNative(value.modifiers)) {
                    module.deoptimize(value)
                }
            }
        } catch (error: Throwable) {
            host.log("Reader drama caller adaptation unavailable: $name ${error.javaClass.simpleName}")
        }
    }

    companion object {
        private const val PREFIX = "com.dragon.read.component.shortvideo.impl.reader.depend."
        private const val SOURCE = "com.dragon.read.GenreCardRequestSource"
        private const val PENDANT = "com.dragon.base.ssconfig.template.ReaderSeriesConsumedShowPendantViewConfig\$a"

        @JvmStatic
        fun promotionFactory(name: String?): Boolean =
            name == "${PREFIX}ShortSeriesParagraphInsertDependProvider" ||
                name == "${PREFIX}ShortSeriesReadGenreCardDependProvider"

        @JvmStatic
        fun requestSignature(name: String?, result: String?, vararg parameters: String?): Boolean =
            name == "e" && result == "boolean" && parameters.size == 3 &&
                parameters[0] == "java.lang.String" && parameters[1] == SOURCE && parameters[2] == "boolean"

        @JvmStatic
        fun preLayoutSignature(result: String?, vararg parameters: String?): Boolean =
            result != null && result != "void" && result != "boolean" &&
                (parameters.size == 1 || parameters.size == 2) &&
                parameters[0] == "com.dragon.read.rpc.model.CellViewData" &&
                (parameters.size == 1 || parameters[1] == "com.dragon.reader.lib.ReaderClient")

        @JvmStatic
        fun blockRequest(master: Boolean, enabled: Boolean, trustedFactory: Boolean): Boolean =
            master && enabled && trustedFactory

        @JvmStatic
        fun blockPendant(master: Boolean, enabled: Boolean, readerVisible: Boolean): Boolean =
            master && enabled && readerVisible
    }
}
