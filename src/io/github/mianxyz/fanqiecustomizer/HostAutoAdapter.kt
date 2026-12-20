package io.github.mianxyz.fanqiecustomizer

import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.Objects
import java.util.function.Consumer

/**
 * Automatic runtime shape-verified fallback adapter for unlisted older (or nearby)
 * versions of `com.dragon.read` and `com.dragon.read.oversea.gp`.
 *
 * Contract:
 * - Never runs for the 9 statically reviewed profiles in [HostSymbolData].
 * - Never initializes target classes (`Class.forName(name, false, loader)`).
 * - Accepts a class only when superclass and implemented interfaces match exactly.
 * - Accepts a method or field only when exact JVM descriptor and `static` modifier match.
 * - Accepts a resource only when [ResourceProbe] confirms it exists in the host APK.
 * - Prevents ambiguous reverse mappings before calling [HostSymbols.registerOwned].
 */
object HostAutoAdapter {
    @Volatile private var activeReport: Report? = null

    /** Pure-Kotlin resource existence hook so unit tests run without Android SDK runtime. */
    fun interface ResourceProbe {
        fun exists(actualName: String): Boolean
    }

    /** Reference profile metadata used during fallback candidate ordering. */
    class Candidate(
        @JvmField val packageName: String,
        @JvmField val versionCode: Long,
        @JvmField val rows: Array<Array<String>>,
        @JvmField val resources: Map<String, String>
    ) {
        fun id(): String = "$packageName#$versionCode"
    }

    /** Immutable summary of a fallback adaptation pass. */
    class Report(
        @JvmField val activated: Boolean,
        @JvmField val targetPackage: String,
        @JvmField val targetCode: Long,
        sourceProfiles: List<String>,
        @JvmField val matchedClasses: Int,
        @JvmField val matchedMethods: Int,
        @JvmField val matchedFields: Int,
        @JvmField val matchedResources: Int,
        @JvmField val rejectedClasses: Int,
        @JvmField val rejectedMembers: Int,
        @JvmField val rejectedResources: Int
    ) {
        @JvmField val sourceProfiles: List<String> = Collections.unmodifiableList(ArrayList(sourceProfiles))

        fun totalMatched(): Int = matchedClasses + matchedMethods + matchedFields + matchedResources

        fun summary(): String {
            if (!activated) return "$targetPackage#$targetCode skipped"
            return "$targetPackage#$targetCode <- $sourceProfiles" +
                " classes=$matchedClasses methods=$matchedMethods fields=$matchedFields" +
                " resources=$matchedResources rejected=${rejectedClasses + rejectedMembers + rejectedResources}"
        }
    }

    @JvmStatic
    fun activeReport(): Report? = activeReport

    @JvmStatic
    fun resetForTest() {
        activeReport = null
    }

    /**
     * Ordered reference profiles from [HostSymbolData]: same package first,
     * then closest version code distance, preferring `refCode <= targetCode` on ties.
     */
    @JvmStatic
    fun candidatesFor(targetPackage: String?, targetCode: Long): List<Candidate> {
        Objects.requireNonNull(targetPackage, "targetPackage")
        val pkgTarget = targetPackage!!
        val count = HostSymbolData.profileCount()
        val indices = ArrayList<Int>(count)
        for (i in 0 until count) indices.add(i)
        indices.sortWith(
            compareBy<Int> { if (HostSymbolData.profilePackage(it) == pkgTarget) 0 else 1 }
                .thenBy { versionDistance(HostSymbolData.profileCode(it).toLong(), targetCode) }
                .thenBy { if (HostSymbolData.profileCode(it) <= targetCode) 0 else 1 }
                .thenBy { HostSymbolData.profileCode(it) }
        )
        val out = ArrayList<Candidate>(count)
        for (i in indices) {
            val pkg = HostSymbolData.profilePackage(i)
            val code = HostSymbolData.profileCode(i).toLong()
            out.add(Candidate(pkg, code, HostSymbolData.validation(pkg, code), HostSymbolData.resourceMap(i)))
        }
        return out
    }

    /**
     * Runs automatic shape-verified adaptation for an unlisted CN/GP host version
     * and registers the verified subset into [HostSymbols] before initialization.
     */
    @JvmStatic
    fun registerFallback(
        pkg: String?,
        code: Long,
        loader: ClassLoader?,
        resourceProbe: ResourceProbe?,
        log: Consumer<String>?
    ): Report {
        if (!Rules.isTargetPackage(pkg) || HostSymbolData.index(pkg, code) >= 0) {
            return Report(false, pkg ?: "", code, emptyList(), 0, 0, 0, 0, 0, 0, 0)
        }
        val report = registerFromCandidates(pkg!!, code, loader, resourceProbe, candidatesFor(pkg, code), log)
        activeReport = report
        return report
    }

    @JvmStatic
    fun registerFromCandidates(
        pkg: String,
        code: Long,
        loader: ClassLoader?,
        resourceProbe: ResourceProbe?,
        candidates: List<Candidate>,
        log: Consumer<String>?
    ): Report {
        val classes = HashMap<String, String>()
        val reverseClasses = HashMap<String, String>()
        val loadedClasses = HashMap<String, Class<*>>()
        val shapes = HashMap<String, Array<String>>()

        val methods = HashMap<String, String>()
        val methodSimple = HashMap<String, String>()
        val methodAmbiguous = HashSet<String>()

        val fields = HashMap<String, String>()
        val fieldSimple = HashMap<String, String>()
        val fieldAmbiguous = HashSet<String>()

        val statics = HashMap<String, Boolean>()
        val methodsByClass = HashMap<Class<*>, Map<String, List<Method>>?>()
        val resources = HashMap<String, String>()
        val reverseResources = HashMap<String, String>()

        val usedSources = LinkedHashSet<String>()
        var exactMethods = 0
        var exactFields = 0
        var rejectedClasses = 0
        var rejectedMembers = 0
        var rejectedResources = 0

        // Pass 1: Verify classes (shape = exact superclass + implemented interfaces).
        for (candidate in candidates) {
            val candClasses = HashMap<String, String>()
            for (row in candidate.rows) {
                if (row.size >= 5 && row[0] == "C") candClasses[row[1]] = row[2]
            }
            for (row in candidate.rows) {
                if (row.size < 5 || row[0] != "C") continue
                val canonical = row[1]
                val actual = row[2]
                if (classes.containsKey(canonical)) continue
                if (reverseClasses.containsKey(actual)) {
                    rejectedClasses++
                    continue
                }
                val found = loadNoInit(actual, loader)
                if (found == null) {
                    rejectedClasses++
                    continue
                }
                val actualParent = when {
                    found.isInterface -> "java.lang.Object"
                    else -> found.superclass?.name ?: ""
                }
                val expectedParent = candClasses.getOrDefault(row[3], row[3])
                if (actualParent != expectedParent) {
                    rejectedClasses++
                    continue
                }
                val actualIfaces = HashSet<String>()
                for (iface in found.interfaces) actualIfaces.add(iface.name)
                val expectedIfaces = HashSet<String>()
                if (row[4].isNotEmpty()) {
                    for (iface in row[4].split(',')) {
                        expectedIfaces.add(candClasses.getOrDefault(iface, iface))
                    }
                }
                if (actualIfaces != expectedIfaces) {
                    rejectedClasses++
                    continue
                }
                classes[canonical] = actual
                reverseClasses[actual] = canonical
                loadedClasses[canonical] = found
                val sortedIfaces = ArrayList(actualIfaces)
                sortedIfaces.sort()
                shapes[canonical] = arrayOf("C", canonical, actual, actualParent, sortedIfaces.joinToString(","))
                usedSources.add(candidate.id())
            }
        }

        // Pass 2: Verify exact method & field signatures + static modifiers on matched classes.
        for (candidate in candidates) {
            for (row in candidate.rows) {
                if (row.size < 8) continue
                val kind = row[0]
                if (kind != "M" && kind != "F") continue
                val owner = row[1]
                val oldName = row[2]
                val canonDesc = row[3]
                val actualOwner = row[4]
                val actualName = row[5]
                val actualDesc = row[6]
                val isStatic = row[7] == "true"
                if (actualOwner != classes[owner]) continue
                val cls = loadedClasses[owner] ?: continue
                if (kind == "M") {
                    val exactKey = "$owner#$oldName$canonDesc"
                    if (methods.containsKey(exactKey)) continue
                    if (!hasExactMethod(cls, actualName, actualDesc, isStatic, methodsByClass)) {
                        rejectedMembers++
                        continue
                    }
                    methods[exactKey] = actualName
                    statics[exactKey] = isStatic
                    exactMethods++
                    recordSimple(methodSimple, methodAmbiguous, "$owner#$oldName", actualName)
                    usedSources.add(candidate.id())
                } else {
                    val exactKey = "$owner#$oldName:$canonDesc"
                    if (fields.containsKey(exactKey)) continue
                    if (!hasExactField(cls, actualName, actualDesc, isStatic)) {
                        rejectedMembers++
                        continue
                    }
                    fields[exactKey] = actualName
                    statics[exactKey] = isStatic
                    exactFields++
                    recordSimple(fieldSimple, fieldAmbiguous, "$owner#$oldName", actualName)
                    usedSources.add(candidate.id())
                }
            }
        }
        for ((k, v) in methodSimple) {
            if (!methodAmbiguous.contains(k)) methods.putIfAbsent(k, v)
        }
        for ((k, v) in fieldSimple) {
            if (!fieldAmbiguous.contains(k)) fields.putIfAbsent(k, v)
        }

        // Pass 3: Verify resources against host APK Resources table.
        if (resourceProbe != null) {
            for (candidate in candidates) {
                for ((canonical, actual) in candidate.resources) {
                    if (resources.containsKey(canonical)) continue
                    if (reverseResources.containsKey(actual)) {
                        rejectedResources++
                        continue
                    }
                    if (!safeResourceExists(resourceProbe, actual)) {
                        rejectedResources++
                        continue
                    }
                    resources[canonical] = actual
                    reverseResources[actual] = canonical
                    usedSources.add(candidate.id())
                }
            }
        }

        val activated = classes.isNotEmpty() || methods.isNotEmpty() || fields.isNotEmpty() || resources.isNotEmpty()
        if (activated) {
            HostSymbols.registerOwned(pkg, code, classes, methods, fields, resources, shapes, statics)
        }
        val report = Report(
            activated, pkg, code, ArrayList(usedSources),
            classes.size, exactMethods, exactFields, resources.size,
            rejectedClasses, rejectedMembers, rejectedResources
        )
        log?.accept("HostAutoAdapter: ${report.summary()}")
        return report
    }

    private fun loadNoInit(className: String, loader: ClassLoader?): Class<*>? = try {
        Class.forName(className, false, loader)
    } catch (_: ClassNotFoundException) {
        null
    } catch (_: LinkageError) {
        null
    } catch (_: SecurityException) {
        null
    }

    private fun versionDistance(refCode: Long, targetCode: Long): Long {
        val hi = maxOf(refCode, targetCode)
        val lo = minOf(refCode, targetCode)
        val diff = hi - lo
        return if (diff < 0L) Long.MAX_VALUE else diff
    }

    private fun declaredMethodsIndex(
        cls: Class<*>,
        cache: MutableMap<Class<*>, Map<String, List<Method>>?>
    ): Map<String, List<Method>>? {
        if (cache.containsKey(cls)) return cache[cls]
        val indexed = try {
            val map = HashMap<String, MutableList<Method>>()
            for (method in cls.declaredMethods) {
                map.getOrPut(method.name) { ArrayList(2) }.add(method)
            }
            map
        } catch (_: LinkageError) {
            null
        } catch (_: SecurityException) {
            null
        }
        cache[cls] = indexed
        return indexed
    }

    private fun hasExactMethod(
        cls: Class<*>,
        name: String,
        actualDesc: String,
        expectedStatic: Boolean,
        cache: MutableMap<Class<*>, Map<String, List<Method>>?>
    ): Boolean {
        val candidates = declaredMethodsIndex(cls, cache)?.get(name) ?: return false
        return try {
            for (method in candidates) {
                if (Modifier.isStatic(method.modifiers) != expectedStatic) continue
                if (methodDescriptor(method) == actualDesc) return true
            }
            false
        } catch (_: LinkageError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun hasExactField(cls: Class<*>, name: String, actualDesc: String, expectedStatic: Boolean): Boolean {
        return try {
            val field = cls.getDeclaredField(name)
            if (Modifier.isStatic(field.modifiers) != expectedStatic) return false
            typeDescriptor(field.type) == actualDesc
        } catch (_: NoSuchFieldException) {
            false
        } catch (_: LinkageError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun methodDescriptor(method: Method): String {
        val sb = StringBuilder("(")
        for (param in method.parameterTypes) sb.append(typeDescriptor(param))
        return sb.append(')').append(typeDescriptor(method.returnType)).toString()
    }

    private fun typeDescriptor(type: Class<*>): String {
        if (type.isPrimitive) {
            return when (type) {
                Void.TYPE -> "V"
                Boolean::class.javaPrimitiveType -> "Z"
                Byte::class.javaPrimitiveType -> "B"
                Short::class.javaPrimitiveType -> "S"
                Char::class.javaPrimitiveType -> "C"
                Int::class.javaPrimitiveType -> "I"
                Long::class.javaPrimitiveType -> "J"
                Float::class.javaPrimitiveType -> "F"
                else -> "D"
            }
        }
        if (type.isArray) return type.name.replace('.', '/')
        return "L${type.name.replace('.', '/')};"
    }

    private fun recordSimple(target: MutableMap<String, String>, ambiguous: MutableSet<String>, key: String, actual: String) {
        if (ambiguous.contains(key)) return
        val prior = target.putIfAbsent(key, actual)
        if (prior != null && prior != actual) {
            target.remove(key)
            ambiguous.add(key)
        }
    }

    private fun safeResourceExists(probe: ResourceProbe, actual: String): Boolean = try {
        probe.exists(actual)
    } catch (_: Throwable) {
        false
    }
}
