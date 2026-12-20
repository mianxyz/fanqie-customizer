package io.github.mianxyz.fanqiecustomizer

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.Objects
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer

/**
 * Central, evidence-fed symbol resolver. No Android or Xposed dependency.
 * Register generated, DEX-reviewed maps before initialize. Identity entries are
 * meaningful evidence; absence is never an obfuscated-name fallback.
 */
object HostSymbols {
    private const val SKIP = "io.github.mianxyz.fanqiecustomizer.__missing_host_symbol__."
    private val PROFILES = HashMap<String, Profile>()
    private val STATIC_SPECS = HashMap<String, Map<String, Boolean>>()
    private val CLASS_SPECS = HashMap<String, Map<String, Array<String>>>()
    @Volatile private var state: State? = null
    private val RESOURCE_LIKE = Regex("[a-z][a-z0-9_]*")

    /**
     * Map keys: classes/resources = canonical name; members = canonicalOwner#oldName.
     * Exact method keys may append JVM parameter descriptors, e.g. #a(I), or
     * a full JVM descriptor, e.g. #a(I)V. Fields may append :descriptor.
     * Values are actual names (member values contain the name only).
     */
    @JvmStatic
    @Synchronized
    fun register(
        packageName: String,
        code: Long,
        classes: Map<String, String>,
        methods: Map<String, String>,
        fields: Map<String, String>,
        resources: Map<String, String>
    ) {
        registerOwned(packageName, code, copy(classes), copy(methods), copy(fields), copy(resources), null, null)
    }

    // Internal builder transfers ownership. External callers still go through defensive copies.
    @JvmStatic
    @Synchronized
    fun registerOwned(
        packageName: String,
        code: Long,
        classes: Map<String, String>,
        methods: Map<String, String>,
        fields: Map<String, String>,
        resources: Map<String, String>,
        shapes: Map<String, Array<String>>?,
        statics: Map<String, Boolean>?
    ) {
        val key = profileKey(packageName, code)
        check(state == null) { "HostSymbols already initialized" }
        require(!PROFILES.containsKey(key)) { "Duplicate profile $key" }
        PROFILES[key] = Profile(classes, methods, fields, resources)
        if (shapes != null) CLASS_SPECS[key] = Collections.unmodifiableMap(shapes)
        if (statics != null) STATIC_SPECS[key] = Collections.unmodifiableMap(statics)
    }

    /**
     * Optional generated validation rows: M/F, canonicalOwner, oldName,
     * canonicalDescriptor, actualOwner, actualName, actualDescriptor, static.
     * Class rows may coexist and are reserved for producer-side shape checks.
     */
    @JvmStatic
    @Synchronized
    fun registerValidation(packageName: String, code: Long, rows: Array<Array<String>>) {
        check(state == null) { "HostSymbols already initialized" }
        val specs = HashMap<String, Boolean>(rows.size)
        val classSpecs = HashMap<String, Array<String>>(rows.size / 2)
        for (row in rows) {
            if (row.size >= 5 && row[0] == "C") {
                classSpecs[row[1]] = row.clone()
                continue
            }
            if (row.isEmpty() || (row[0] != "M" && row[0] != "F")) continue
            require(row.size >= 8 && (row[7] == "true" || row[7] == "false")) { "Invalid static shape row" }
            val key = "${row[1]}#${row[2]}${if (row[0] == "F") ":" else ""}${row[3]}"
            val isStatic = row[7].toBoolean()
            val prior = specs.put(key, isStatic)
            require(prior == null || prior == isStatic) { "Conflicting static shape $key" }
        }
        val pKey = profileKey(packageName, code)
        STATIC_SPECS[pKey] = Collections.unmodifiableMap(specs)
        CLASS_SPECS[pKey] = Collections.unmodifiableMap(classSpecs)
    }

    /** The first call wins for this process. Baseline performs no profile work or logging. */
    @JvmStatic
    @Synchronized
    fun initialize(packageName: String, code: Long, loader: ClassLoader?, log: Consumer<String>?) {
        if (state != null) return
        val baseline = packageName == "com.dragon.read" && code == 73932L
        val key = profileKey(packageName, code)
        val next = State(key, baseline, if (baseline) null else PROFILES[key], loader, log)
        state = next
        if (!baseline && next.profile == null) next.logOnce("profile", "unknown profile; obfuscated symbols skipped")
    }

    @JvmStatic
    fun books(): BookProfile? = state?.books

    @JvmStatic
    fun usesMallCard(): Boolean {
        val s = state ?: return false
        return s.key == "com.dragon.read#74732" || s.key == "com.dragon.read#74932" || s.key == "com.dragon.read#75117"
    }

    @JvmStatic
    fun isBaseline(): Boolean {
        val s = state
        return s == null || s.baseline
    }

    /**
     * Atomic preflight: full JVM descriptors validate member shape; simple
     * owner#name keys validate declaration presence only, leaving exact shape
     * checks to the caller. This runs before a caller installs its hooks.
     * Empty dependencies are not evidence for a nonbaseline capability.
     */
    @JvmStatic
    fun requireCapability(
        module: String,
        classes: Array<String>,
        methods: Array<String>,
        fields: Array<String>,
        resources: Array<String>
    ): Boolean {
        if (isBaseline()) return true
        val s = state!!
        Objects.requireNonNull(module, "module")
        return try {
            val profile = s.profile ?: throw IllegalArgumentException("unknown profile")
            if (classes.size + methods.size + fields.size + resources.isEmpty().let { if (it) 0 else resources.size } == 0) {
                throw IllegalArgumentException("empty dependency inventory")
            }
            for (cls in classes) type(cls, s.loader)
            for (key in methods) {
                val hash = key.indexOf('#')
                val start = key.indexOf('(', hash + 1)
                val end = key.indexOf(')', start + 1)
                require(hash >= 1) { "method owner required $key" }
                if (start < 0) {
                    val cls = type(key.substring(0, hash), s.loader)
                    val mapped = profile.methods[key] ?: throw IllegalArgumentException("missing method $key")
                    var found = false
                    for (method in cls.declaredMethods) {
                        if (method.name == mapped) {
                            found = true
                            break
                        }
                    }
                    if (!found) throw NoSuchMethodException(key)
                    continue
                }
                require(end >= 0 && end != key.length - 1) { "complete method descriptor required $key" }
                val owner = key.substring(0, hash)
                val old = key.substring(hash + 1, start)
                val cls = type(owner, s.loader)
                val mapped = profile.methods[key] ?: throw IllegalArgumentException("missing method $key")
                var found = false
                for (method in cls.declaredMethods) {
                    if (method.name != mapped) continue
                    val desc = StringBuilder("(")
                    for (param in method.parameterTypes) desc.append(descriptor(s, param))
                    desc.append(')').append(descriptor(s, method.returnType))
                    if (desc.toString() == key.substring(start) && staticMatches(s, key, method.modifiers)) {
                        found = true
                        break
                    }
                }
                if (!found) throw NoSuchMethodException("$owner#$old")
            }
            for (key in fields) {
                val hash = key.indexOf('#')
                val colon = key.indexOf(':', hash + 1)
                require(hash >= 1) { "field owner required $key" }
                if (colon < 0) {
                    val cls = type(key.substring(0, hash), s.loader)
                    val mapped = profile.fields[key] ?: throw IllegalArgumentException("missing field $key")
                    cls.getDeclaredField(mapped)
                    continue
                }
                val cls = type(key.substring(0, hash), s.loader)
                val mapped = profile.fields[key] ?: throw IllegalArgumentException("missing field $key")
                val field = cls.getDeclaredField(mapped)
                if (descriptor(s, field.type) != key.substring(colon + 1) || !staticMatches(s, key, field.modifiers)) {
                    throw NoSuchFieldException(key)
                }
            }
            for (resource in resources) {
                if (!profile.resources.containsKey(resource)) throw IllegalArgumentException("missing resource $resource")
            }
            true
        } catch (error: ReflectiveOperationException) {
            logCapabilitySkip(s, module, error)
        } catch (error: LinkageError) {
            logCapabilitySkip(s, module, error)
        } catch (error: RuntimeException) {
            logCapabilitySkip(s, module, error)
        }
    }

    private fun logCapabilitySkip(s: State, module: String, error: Throwable): Boolean {
        s.logOnce("capability:$module", "capability $module skip (${error.javaClass.simpleName}: ${error.message})")
        return false
    }

    @JvmStatic
    fun name(canonical: String?): String {
        Objects.requireNonNull(canonical, "canonical")
        val target = canonical!!
        val s = state
        if (s == null || s.baseline) return target
        if (target == "void" || target == "boolean" || target == "byte" || target == "short" ||
            target == "char" || target == "int" || target == "long" || target == "float" || target == "double"
        ) return target
        // Class.getName() array notation, not source-language T[] notation.
        if (target.startsWith("[")) {
            var depth = 0
            while (depth < target.length && target[depth] == '[') depth++
            val component = target.substring(depth)
            if (component.length == 1 && "ZBSCIJFD".contains(component)) return target
            if (component.startsWith("L") && component.endsWith(";") && component.length > 2) {
                val mapped = name(component.substring(1, component.length - 1))
                if (!mapped.startsWith(SKIP)) return "${target.substring(0, depth)}L$mapped;"
            }
            return skip(s, "class", target)
        }
        val actual = s.profile?.classes?.get(target)
        if (actual != null) return actual
        if (stableClass(target)) return target
        return skip(s, "class", target)
    }

    @JvmStatic
    @Throws(ClassNotFoundException::class)
    fun type(canonical: String?, loader: ClassLoader?): Class<*> {
        // Preserve Class.forName(..., false, loader): never initialize the target.
        val actual = name(canonical)
        if (actual.startsWith(SKIP)) throw ClassNotFoundException(actual)
        val s = state
        val cacheable = s != null && loader === s.loader
        if (cacheable) {
            s.types[canonical!!]?.let { return it }
        }
        return try {
            val found = Class.forName(actual, false, loader)
            val shape = if (s == null || s.baseline) null else s.classSpec(canonical!!)
            if (shape != null) {
                val parent = when {
                    found.isInterface -> "java.lang.Object"
                    else -> found.superclass?.name ?: ""
                }
                val ifaceArray = found.interfaces
                if (found.name != shape.actual || parent != shape.parent || ifaceArray.size != shape.interfaces.size) {
                    throw ClassNotFoundException("Class shape mismatch $canonical")
                }
                for (iface in ifaceArray) {
                    if (!shape.interfaces.contains(iface.name)) {
                        throw ClassNotFoundException("Class shape mismatch $canonical")
                    }
                }
            }
            if (cacheable) s.rememberType(canonical!!, found)
            found
        } catch (error: ClassNotFoundException) {
            failure("class", canonical!!, error)
            throw error
        } catch (error: LinkageError) {
            failure("class", canonical!!, error)
            throw error
        }
    }

    @JvmStatic
    @Throws(ClassNotFoundException::class)
    fun type(canonical: String?): Class<*> {
        val s = state
        return type(canonical, if (s == null) HostSymbols::class.java.classLoader else s.loader)
    }

    @JvmStatic
    fun resourceName(canonical: String?): String {
        Objects.requireNonNull(canonical, "canonical")
        val target = canonical!!
        val s = state
        if (s == null || s.baseline) return target
        return s.profile?.resources?.get(target) ?: skip(s, "resource", target)
    }

    @JvmStatic
    fun canonicalResource(actual: String?): String {
        Objects.requireNonNull(actual, "actual")
        val target = actual!!
        val s = state
        if (s == null || s.baseline) return target
        s.profile?.reverseResources?.get(target)?.let { return it }
        s.logOnce("reverse-resource", "unmapped actual resources skipped")
        return "${SKIP}reverse_resource.$target"
    }

    /**
     * Exact class/resource literal conversion, never substring replacement.
     * Other text (labels, enum constants) is retained. Resource-like lower-case
     * identifiers use the explicit resource map; callers can use resourceName
     * for resource names outside this conventional shape.
     */
    @JvmStatic
    fun literal(canonical: String?): String {
        Objects.requireNonNull(canonical, "canonical")
        val target = canonical!!
        val s = state
        if (s == null || s.baseline) return target
        s.profile?.let { p ->
            p.classes[target]?.let { return it }
            p.resources[target]?.let { return it }
        }
        if (target.indexOf('.') >= 0 && target.indexOf(' ') < 0) return name(target)
        if (RESOURCE_LIKE.matches(target)) return resourceName(target)
        return target
    }

    @JvmStatic
    fun canonical(actual: String?): String {
        Objects.requireNonNull(actual, "actual")
        val s = state
        return if (s == null || s.baseline) actual!! else canonicalClass(s, actual!!)
    }

    /** Optional diagnostics may test registration without emitting missing-symbol logs. */
    @JvmStatic
    fun hasMethodMapping(owner: String, original: String, descriptor: String): Boolean {
        val s = state
        return s == null || s.baseline || (s.profile != null && s.profile.methods.containsKey("$owner#$original$descriptor"))
    }

    @JvmStatic
    fun methodName(owner: String?, original: String?): String = namedMember(owner, original, true)

    @JvmStatic
    fun fieldName(owner: String?, original: String?): String = namedMember(owner, original, false)

    private fun namedMember(owner: String?, original: String?, method: Boolean): String {
        Objects.requireNonNull(owner, "owner")
        Objects.requireNonNull(original, "original")
        val s = state
        if (s == null || s.baseline) return original!!
        val key = "${canonicalClass(s, owner!!)}#$original"
        val actual = s.profile?.let { (if (method) it.methods else it.fields)[key] }
        if (actual != null) return actual
        if (platformClass(owner)) return original!!
        return skip(s, if (method) "method" else "field", key)
    }

    @JvmStatic
    fun methodName(owner: Class<*>?, original: String?): String = memberName(owner, original, null, null, true)

    @JvmStatic
    fun fieldName(owner: Class<*>?, original: String?): String = memberName(owner, original, null, null, false)

    /**
     * Public lookup only: inherited declarations are resolved through their real
     * declaring owner. Different mapped names across overloads are ambiguous.
     * Use the parameter overload when the caller has an exact getMethod signature.
     */
    @JvmStatic
    fun publicMethodName(owner: Class<*>?, original: String?): String = publicMethodName0(owner, original, null)

    @JvmStatic
    fun publicMethodName(owner: Class<*>?, original: String?, vararg types: Class<*>): String =
        publicMethodName0(owner, original, Objects.requireNonNull(types, "types"))

    private fun publicMethodName0(owner: Class<*>?, original: String?, types: Array<out Class<*>>?): String {
        Objects.requireNonNull(owner, "owner")
        Objects.requireNonNull(original, "original")
        val cls = owner!!
        val orig = original!!
        val s = state
        if (s == null || s.baseline) return orig
        // Reuse verified lookups for both untyped and exact-parameter overloads.
        val cached = if (types == null) s.methods.lookup(cls, orig) else s.methods.lookupTyped(cls, orig, types)
        if (cached != null) return if (cached === NameCache.MISSING) skip(s, "public-method", "${cls.name}#$orig") else cached
        val names = HashSet<String>()
        try {
            for (method in cls.methods) {
                if (types != null && !types.contentEquals(method.parameterTypes)) continue
                val verified = if (platformClass(method.declaringClass.name)) {
                    method.name == orig
                } else {
                    publicCandidateMatches(s, method, orig)
                }
                if (!verified) continue
                val visible = cls.getMethod(method.name, *method.parameterTypes)
                if (visible == method) names.add(method.name)
            }
            if (names.size == 1) {
                val resolved = names.iterator().next()
                if (types == null) s.methods.remember(cls, orig, resolved, s.loader)
                else s.methods.rememberTyped(cls, orig, types, resolved, s.loader)
                return resolved
            }
        } catch (error: ReflectiveOperationException) {
            failure("public-method", "${cls.name}#$orig", error)
        } catch (error: LinkageError) {
            failure("public-method", "${cls.name}#$orig", error)
        }
        if (types == null) s.methods.rememberMissing(cls, orig, s.loader)
        else s.methods.rememberTypedMissing(cls, orig, types, s.loader)
        return skip(s, "public-method", "${cls.name}#$orig")
    }

    private fun publicCandidateMatches(s: State, method: Method, original: String): Boolean {
        val profile = s.profile ?: return false
        val desc = StringBuilder("(")
        for (parameter in method.parameterTypes) desc.append(descriptor(s, parameter))
        desc.append(')').append(descriptor(s, method.returnType))
        val key = "${canonicalClass(s, method.declaringClass.name)}#$original$desc"
        val expected = profile.methods[key]
        return expected != null && method.name == expected && staticMatches(s, key, method.modifiers)
    }

    /** Public field lookup includes real superclass/interface declarations only. */
    @JvmStatic
    fun publicFieldName(owner: Class<*>?, original: String?): String {
        Objects.requireNonNull(owner, "owner")
        Objects.requireNonNull(original, "original")
        val cls = owner!!
        val orig = original!!
        val s = state
        if (s == null || s.baseline) return orig
        s.fields.lookup(cls, orig)?.let { return if (it === NameCache.MISSING) skip(s, "public-field", "${cls.name}#$orig") else it }
        val names = HashSet<String>()
        try {
            for (field in cls.fields) {
                val verified = if (platformClass(field.declaringClass.name)) {
                    field.name == orig
                } else {
                    matches(field, orig)
                }
                if (verified && cls.getField(field.name) == field) names.add(field.name)
            }
            if (names.size == 1) {
                val resolved = names.iterator().next()
                s.fields.remember(cls, orig, resolved, s.loader)
                return resolved
            }
        } catch (error: ReflectiveOperationException) {
            failure("public-field", "${cls.name}#$orig", error)
        } catch (error: LinkageError) {
            failure("public-field", "${cls.name}#$orig", error)
        }
        s.fields.rememberMissing(cls, orig, s.loader)
        return skip(s, "public-field", "${cls.name}#$orig")
    }

    /** Full-descriptor predicate for overload iteration; missing evidence is false. */
    @JvmStatic
    fun matches(actual: Method?, original: String?): Boolean {
        Objects.requireNonNull(actual, "actual")
        Objects.requireNonNull(original, "original")
        val m = actual!!
        val orig = original!!
        val s = state
        if (s == null || s.baseline) return m.name == orig
        val profile = s.profile ?: return false
        val prefix = "${canonicalClass(s, m.declaringClass.name)}#$orig"
        val allowed = profile.methodActualNames[prefix]
        if (allowed == null || !allowed.contains(m.name)) return false
        val desc = StringBuilder("(")
        return try {
            for (param in m.parameterTypes) desc.append(descriptor(s, param))
            desc.append(')').append(descriptor(s, m.returnType))
            val key = "$prefix$desc"
            val expected = profile.methods[key]
            if (expected == null) {
                skip(s, "method", key)
                false
            } else {
                m.name == expected && staticMatches(s, key, m.modifiers)
            }
        } catch (error: LinkageError) {
            failure("method", orig, error)
            false
        }
    }

    @JvmStatic
    fun matches(actual: Field?, original: String?): Boolean {
        Objects.requireNonNull(actual, "actual")
        Objects.requireNonNull(original, "original")
        val f = actual!!
        val orig = original!!
        val s = state
        if (s == null || s.baseline) return f.name == orig
        val profile = s.profile ?: return false
        val prefix = "${canonicalClass(s, f.declaringClass.name)}#$orig"
        val allowed = profile.fieldActualNames[prefix]
        if (allowed == null || !allowed.contains(f.name)) return false
        return try {
            val key = "$prefix:${descriptor(s, f.type)}"
            val expected = profile.fields[key]
            if (expected == null) {
                skip(s, "field", key)
                false
            } else {
                f.name == expected && staticMatches(s, key, f.modifiers)
            }
        } catch (error: LinkageError) {
            failure("field", orig, error)
            false
        }
    }

    @JvmStatic
    @Throws(NoSuchMethodException::class)
    fun method(owner: Class<*>?, original: String?, vararg types: Class<*>): Method =
        resolveMethod(owner, original, null, types)

    @JvmStatic
    @Throws(NoSuchMethodException::class)
    fun methodReturning(owner: Class<*>?, original: String?, expectedReturn: Class<*>?, vararg types: Class<*>): Method =
        resolveMethod(owner, original, Objects.requireNonNull(expectedReturn), types)

    @Throws(NoSuchMethodException::class)
    private fun resolveMethod(
        owner: Class<*>?,
        original: String?,
        expectedReturn: Class<*>?,
        types: Array<out Class<*>>
    ): Method {
        Objects.requireNonNull(types, "types")
        val actual = memberName(owner, original, types, expectedReturn, true)
        if (actual.startsWith(SKIP)) throw NoSuchMethodException(actual)
        val cls = owner!!
        return try {
            val found = cls.getDeclaredMethod(actual, *types)
            if (expectedReturn != null && found.returnType != expectedReturn) {
                throw NoSuchMethodException("${cls.name}#$actual return type mismatch")
            }
            found
        } catch (error: NoSuchMethodException) {
            failure("method", "${cls.name}#$original", error)
            throw error
        } catch (error: LinkageError) {
            failure("method", "${cls.name}#$original", error)
            throw error
        }
    }

    @JvmStatic
    @Throws(NoSuchFieldException::class)
    fun field(owner: Class<*>?, original: String?): Field = fieldOfType(owner, original, null)

    @JvmStatic
    @Throws(NoSuchFieldException::class)
    fun fieldOfType(owner: Class<*>?, original: String?, expectedType: Class<*>?): Field {
        val actual = memberName(owner, original, null, expectedType, false)
        if (actual.startsWith(SKIP)) throw NoSuchFieldException(actual)
        val cls = owner!!
        return try {
            val found = cls.getDeclaredField(actual)
            if (expectedType != null && found.type != expectedType) {
                throw NoSuchFieldException("${cls.name}#$actual field type mismatch")
            }
            found
        } catch (error: NoSuchFieldException) {
            failure("field", "${cls.name}#$original", error)
            throw error
        } catch (error: LinkageError) {
            failure("field", "${cls.name}#$original", error)
            throw error
        }
    }

    private fun memberName(
        owner: Class<*>?,
        original: String?,
        types: Array<out Class<*>>?,
        expected: Class<*>?,
        method: Boolean
    ): String {
        Objects.requireNonNull(owner, "owner")
        Objects.requireNonNull(original, "original")
        val s = state
        if (s == null || s.baseline) return original!!
        val actualOwner = owner!!.name
        val canonicalOwner = canonicalClass(s, actualOwner)
        val key = "$canonicalOwner#$original"
        val map = s.profile?.let { if (method) it.methods else it.fields } ?: emptyMap()
        var mapped: String? = null
        if (method && types != null) {
            val parameters = StringBuilder("(")
            for (type in types) parameters.append(descriptor(s, type))
            parameters.append(')')
            val exact = "$key$parameters"
            if (expected != null) mapped = map[exact + descriptor(s, expected)]
            if (mapped == null) mapped = map[exact]
            if (mapped == null) mapped = map[key]
            // With no return constraint, accept a unique name across full descriptors.
            if (mapped == null && expected == null) mapped = uniqueValue(map, exact)
        } else if (!method && expected != null) {
            mapped = map["$key:${descriptor(s, expected)}"]
        }
        if (mapped == null) mapped = map[key]
        if (mapped != null) return mapped
        // Platform methods are stable; host obfuscated names require a row even
        // when their declaring class itself is descriptive.
        if (platformClass(actualOwner)) return original!!
        return skip(s, if (method) "method" else "field", key)
    }

    private fun staticMatches(s: State, key: String, modifiers: Int): Boolean {
        val expected = STATIC_SPECS[s.key]?.get(key)
        val matches = expected == null || expected == Modifier.isStatic(modifiers)
        if (!matches) s.logOnce("static:$key", "member skip $key (static shape mismatch)")
        return matches
    }

    private fun uniqueValue(map: Map<String, String>, prefix: String): String? {
        var value: String? = null
        for ((k, v) in map) {
            if (!k.startsWith(prefix) || k.length == prefix.length) continue
            if (value != null && value != v) return null
            value = v
        }
        return value
    }

    private fun descriptor(s: State, type: Class<*>?): String {
        Objects.requireNonNull(type, "parameter type")
        val t = type!!
        if (t.isArray) return "[${descriptor(s, t.componentType)}"
        if (!t.isPrimitive) return "L${canonicalClass(s, t.name).replace('.', '/')};"
        return when (t) {
            Void.TYPE -> "V"
            Boolean::class.javaPrimitiveType -> "Z"
            Byte::class.javaPrimitiveType -> "B"
            Char::class.javaPrimitiveType -> "C"
            Short::class.javaPrimitiveType -> "S"
            Int::class.javaPrimitiveType -> "I"
            Long::class.javaPrimitiveType -> "J"
            Float::class.javaPrimitiveType -> "F"
            else -> "D"
        }
    }

    private fun canonicalClass(s: State, actual: String): String =
        s.profile?.reverseClasses?.get(actual) ?: actual

    private fun platformClass(name: String): Boolean =
        name.startsWith("java.") || name.startsWith("javax.") ||
            name.startsWith("android.") || name.startsWith("dalvik.") ||
            name.startsWith("org.xml.") || name.startsWith("org.w3c.")

    private fun stableClass(name: String): Boolean {
        if (platformClass(name)) return true
        val dot = name.lastIndexOf('.')
        if (dot < 0) return false
        // Descriptive packaged classes remain loadable; short/anonymous nested
        // names and lowercase R8 names require reviewed mapping entries.
        var start = dot + 1
        val len = name.length
        while (true) {
            val sep = name.indexOf('$', start)
            val end = if (sep < 0) len else sep
            if (end - start < 4 || !name[start].isUpperCase()) return false
            if (sep < 0) return true
            start = sep + 1
        }
    }

    private fun failure(kind: String, symbol: String, error: Throwable) {
        val s = state
        if (s != null && !s.baseline) {
            s.logOnce("shape:$kind:$symbol", "$kind skip $symbol (shape/dependency ${error.javaClass.simpleName})")
        }
    }

    private fun skip(s: State, kind: String, symbol: String): String {
        s.logOnce("$kind:$symbol", "$kind skip $symbol (no DEX mapping)")
        return "$SKIP${kind.replace('-', '_')}.$symbol"
    }

    private fun profileKey(packageName: String?, code: Long): String =
        "${Objects.requireNonNull(packageName, "packageName")}#$code"

    @JvmStatic
    @Synchronized
    fun resetForTest() {
        state = null
        PROFILES.clear()
        STATIC_SPECS.clear()
        CLASS_SPECS.clear()
    }

    @JvmStatic
    @Synchronized
    fun setForTest(packageName: String, code: Long, loader: ClassLoader?, log: Consumer<String>?) {
        state = null
        initialize(packageName, code, loader, log)
    }

    private fun copy(input: Map<String, String>): Map<String, String> {
        Objects.requireNonNull(input, "mapping")
        val result = HashMap<String, String>(input.size * 4 / 3 + 1)
        for ((key, value) in input) {
            Objects.requireNonNull(key, "mapping key")
            Objects.requireNonNull(value, "mapping value")
            require(key.isNotEmpty() && value.isNotEmpty()) { "Empty mapping" }
            result[key] = value
        }
        return result
    }

    private fun reverse(input: Map<String, String>): Map<String, String> {
        val result = HashMap<String, String>(input.size * 4 / 3 + 1)
        val ambiguous = HashSet<String>()
        for ((k, v) in input) {
            val prior = result.put(v, k)
            if (prior != null && prior != k) ambiguous.add(v)
        }
        require(ambiguous.isEmpty()) { "Ambiguous reverse mapping $ambiguous" }
        return Collections.unmodifiableMap(result)
    }

    private class ClassSpec(row: Array<String>) {
        val actual: String = row[2]
        val parent: String = row[3]
        val interfaces: Set<String> = if (row[4].isEmpty()) {
            emptySet()
        } else {
            HashSet<String>().apply { Collections.addAll(this, *row[4].split(',').toTypedArray()) }.let {
                Collections.unmodifiableSet(it)
            }
        }
    }

    private fun indexActualNames(map: Map<String, String>, delimiter: Char): Map<String, Set<String>> {
        val index = HashMap<String, MutableSet<String>>(map.size)
        for ((key, value) in map) {
            val hash = key.indexOf('#')
            if (hash < 1) continue
            val cut = key.indexOf(delimiter, hash + 1)
            val prefix = if (cut < 0) key else key.substring(0, cut)
            index.computeIfAbsent(prefix) { HashSet(2) }.add(value)
        }
        return Collections.unmodifiableMap(index)
    }

    private class Profile(
        c: Map<String, String>,
        m: Map<String, String>,
        f: Map<String, String>,
        r: Map<String, String>
    ) {
        val classes: Map<String, String> = Collections.unmodifiableMap(c)
        val methods: Map<String, String> = Collections.unmodifiableMap(m)
        val fields: Map<String, String> = Collections.unmodifiableMap(f)
        val resources: Map<String, String> = Collections.unmodifiableMap(r)
        val reverseClasses: Map<String, String> = reverse(classes)
        val reverseResources: Map<String, String> = reverse(resources)
        val methodActualNames: Map<String, Set<String>> = indexActualNames(methods, '(')
        val fieldActualNames: Map<String, Set<String>> = indexActualNames(fields, ':')
    }

    // Separate namespaces, owned by the active profile. Only unambiguous successes are cached.
    private class NameCache {
        private class Resolved(val owner: Class<*>, val original: String, val name: String)
        private class TypedKey(
            val owner: Class<*>,
            val original: String,
            val types: Array<out Class<*>>
        ) {
            private val hash: Int = 31 * (31 * System.identityHashCode(owner) + original.hashCode()) + types.contentHashCode()
            override fun hashCode(): Int = hash
            override fun equals(other: Any?): Boolean =
                this === other || (other is TypedKey && owner === other.owner && original == other.original && types.contentEquals(other.types))
        }

        @Volatile private var recent: Resolved? = null
        private val publicNames = ConcurrentHashMap<Class<*>, ConcurrentHashMap<String, Resolved>>()
        private val typedNames = ConcurrentHashMap<TypedKey, String>()

        fun lookup(owner: Class<*>, original: String): String? {
            val r = recent
            if (r != null && r.owner === owner && original == r.original) return r.name
            val resolved = publicNames[owner]?.get(original) ?: return null
            recent = resolved
            return resolved.name
        }

        fun lookupTyped(owner: Class<*>, original: String, types: Array<out Class<*>>): String? =
            typedNames[TypedKey(owner, original, types)]

        fun rememberMissing(owner: Class<*>, original: String, loader: ClassLoader?) {
            remember(owner, original, MISSING, loader)
        }

        fun rememberTypedMissing(owner: Class<*>, original: String, types: Array<out Class<*>>, loader: ClassLoader?) {
            rememberTyped(owner, original, types, MISSING, loader)
        }

        fun remember(owner: Class<*>, original: String, name: String, loader: ClassLoader?) {
            // A plugin's temporary class loader must not be kept alive by the host.
            if (!cacheableLoader(owner.classLoader, loader)) return
            val r = Resolved(owner, original, name)
            publicNames.computeIfAbsent(owner) { ConcurrentHashMap() }[original] = r
            recent = r
        }

        fun rememberTyped(owner: Class<*>, original: String, types: Array<out Class<*>>, name: String, loader: ClassLoader?) {
            if (!cacheableLoader(owner.classLoader, loader)) return
            for (t in types) if (!cacheableLoader(t.classLoader, loader)) return
            typedNames[TypedKey(owner, original, types.clone())] = name
        }

        companion object {
            val MISSING = String(charArrayOf('\u0000'))
        }
    }

    private fun cacheableLoader(source: ClassLoader?, activeLoader: ClassLoader?): Boolean =
        source == null || source === activeLoader || source === HostSymbols::class.java.classLoader

    private class State(
        val key: String,
        val baseline: Boolean,
        val profile: Profile?,
        val loader: ClassLoader?,
        val log: Consumer<String>?
    ) {
        val books: BookProfile? = BookProfile.find(key)
        val logged: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val methods = NameCache()
        val fields = NameCache()
        val types = ConcurrentHashMap<String, Class<*>>()
        val classSpecs = ConcurrentHashMap<String, ClassSpec>()

        fun classSpec(canonical: String): ClassSpec? {
            classSpecs[canonical]?.let { return it }
            val row = CLASS_SPECS[key]?.get(canonical) ?: return null
            return ClassSpec(row).also { classSpecs[canonical] = it }
        }

        fun rememberType(canonical: String, found: Class<*>) {
            if (cacheableLoader(found.classLoader, loader)) types[canonical] = found
        }

        fun logOnce(id: String, message: String) {
            if (log != null && logged.add(id)) {
                try {
                    log.accept("HostSymbols[$key] $message")
                } catch (_: RuntimeException) {
                    // diagnostics never break resolution
                }
            }
        }
    }
}
