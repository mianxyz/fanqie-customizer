package io.github.mianxyz.fanqiecustomizer

import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolve the exact state factory exposed by this build of Compose. */
object ComposeState {
    private const val OWNER = "androidx.compose.runtime.SnapshotStateKt"
    private const val SINGLE = "(Ljava/lang/Object;)Landroidx/compose/runtime/MutableState;"

    @JvmStatic
    @Throws(ReflectiveOperationException::class)
    fun factory(loader: ClassLoader?): Method {
        val type = HostSymbols.type(OWNER, loader)
        val compact = !HostSymbols.isBaseline() && HostSymbols.hasMethodMapping(OWNER, "mutableStateOf", SINGLE)
        val name = if (compact) "mutableStateOf" else "mutableStateOf\$default"
        val args: Array<Class<*>> = if (compact) {
            arrayOf(Any::class.java)
        } else {
            arrayOf(
                Any::class.java,
                HostSymbols.type("androidx.compose.runtime.SnapshotMutationPolicy", loader),
                Int::class.javaPrimitiveType!!,
                Any::class.java
            )
        }
        val factory = type.getMethod(HostSymbols.publicMethodName(type, name, *args), *args)
        if (!Modifier.isStatic(factory.modifiers) ||
            factory.returnType != HostSymbols.type("androidx.compose.runtime.MutableState", loader)
        ) {
            throw NoSuchMethodException(name)
        }
        return factory
    }

    @JvmStatic
    @Throws(ReflectiveOperationException::class)
    fun initial(loader: ClassLoader?): Any? {
        val factory = factory(loader)
        return if (factory.parameterCount == 1) factory.invoke(null, 0)
        else factory.invoke(null, 0, null, 2, null)
    }
}
