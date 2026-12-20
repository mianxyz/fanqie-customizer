package io.github.mianxyz.fanqiecustomizer

import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.TreeMap

/**
 * Pure-Kotlin JSON backup serializer/deserializer for Pulp settings.
 * Strictly enforces PrivacyRules whitelist and Rules integer bounds with zero external dependencies.
 */
object SettingsBackup {
    const val FORMAT = "pulp-settings-v1"
    const val MAX_BYTES = 65536

    class Result(
        flags: Map<String, Boolean>,
        ints: Map<String, Int>,
        @JvmField val skipped: Int
    ) {
        @JvmField val flags: Map<String, Boolean> = Collections.unmodifiableMap(TreeMap(flags))
        @JvmField val ints: Map<String, Int> = Collections.unmodifiableMap(TreeMap(ints))
    }

    class Diff(
        @JvmField val flagChanges: Int,
        @JvmField val intChanges: Int,
        previewKeys: List<String>
    ) {
        @JvmField val previewKeys: List<String> = Collections.unmodifiableList(previewKeys)

        fun totalChanges(): Int = flagChanges + intChanges
    }

    /** Compute exact differences before importing, without mutating current settings. */
    @JvmStatic
    fun diff(currentFlags: Map<String, Boolean>?, currentInts: Map<String, Int>?, next: Result): Diff {
        var fc = 0
        var ic = 0
        val samples = ArrayList<String>()
        for ((k, v) in next.flags) {
            val oldVal = if (currentFlags != null && currentFlags.containsKey(k)) {
                currentFlags[k] == true
            } else {
                Rules.defaultOn(k)
            }
            if (oldVal != v) {
                fc++
                if (samples.size < 8) samples.add("$k：${if (oldVal) "开" else "关"} → ${if (v) "开" else "关"}")
            }
        }
        for ((k, v) in next.ints) {
            val oldVal = if (currentInts != null && currentInts.containsKey(k)) {
                currentInts[k]!!
            } else {
                Rules.intDefault(k)
            }
            if (oldVal != v) {
                ic++
                if (samples.size < 8) samples.add("$k：$oldVal → $v")
            }
        }
        return Diff(fc, ic, samples)
    }

    @JvmStatic
    fun encode(rawFlags: Map<String, Boolean?>?, rawInts: Map<String, Int?>?): String {
        val flags = TreeMap<String, Boolean>()
        val ints = TreeMap<String, Int>()
        var legacyDocked = false
        if (rawFlags != null) {
            for ((k, v) in rawFlags) {
                if (v == null) continue
                if (k == "glass_bottom_bar_docked") {
                    legacyDocked = v
                    continue
                }
                if (PrivacyRules.settingKey(k) && !PrivacyRules.isIntKey(k)) flags[k] = v
            }
        }
        if (rawInts != null) {
            for ((k, v) in rawInts) {
                if (v != null && PrivacyRules.isIntKey(k)) ints[k] = Rules.clampInt(k, v)
            }
        }
        if (legacyDocked) {
            flags["glass_bottom_bar_floating"] = true
            ints["glass_bar_style"] = 1
        }
        val sb = StringBuilder(1024)
        sb.append("{\n  \"format\": \"").append(FORMAT).append("\",\n  \"flags\": {")
        var i = 0
        for ((k, v) in flags) {
            sb.append(if (i++ == 0) "\n" else ",\n").append("    \"").append(k).append("\": ").append(v)
        }
        sb.append(if (flags.isEmpty()) "},\n" else "\n  },\n")
        sb.append("  \"ints\": {")
        i = 0
        for ((k, v) in ints) {
            sb.append(if (i++ == 0) "\n" else ",\n").append("    \"").append(k).append("\": ").append(v)
        }
        sb.append(if (ints.isEmpty()) "}\n}\n" else "\n  }\n}\n")
        return sb.toString()
    }

    @JvmStatic
    fun decode(json: String?): Result {
        if (json == null) throw IllegalArgumentException("Empty backup")
        if (json.length > MAX_BYTES || json.toByteArray(StandardCharsets.UTF_8).size > MAX_BYTES) {
            throw IllegalArgumentException("Backup too large")
        }
        val p = Parser(json)
        val root = p.parseValue()
        p.skipWs()
        if (!p.eof() || root !is Map<*, *>) throw IllegalArgumentException("Invalid JSON object")
        val fmt = root["format"]
        if (FORMAT != fmt) throw IllegalArgumentException("Unsupported backup format")

        val flags = TreeMap<String, Boolean>()
        val ints = TreeMap<String, Int>()
        var skipped = 0
        var legacyDocked = false
        val rawFlags = root["flags"]
        if (rawFlags != null) {
            if (rawFlags !is Map<*, *>) throw IllegalArgumentException("Invalid flags section")
            for ((rawK, v) in rawFlags) {
                val k = rawK.toString()
                if (k == "glass_bottom_bar_docked" && v is Boolean) {
                    legacyDocked = v
                    continue
                }
                if (Rules.LEGACY_GLASS_BAR == k && v is Boolean) {
                    if (v && !flags.containsKey("glass_bottom_bar_floating")) legacyDocked = true
                    continue
                }
                if (PrivacyRules.settingKey(k) && !PrivacyRules.isIntKey(k) && v is Boolean) {
                    flags[k] = v
                } else {
                    skipped++
                }
            }
        }
        val rawInts = root["ints"]
        if (rawInts != null) {
            if (rawInts !is Map<*, *>) throw IllegalArgumentException("Invalid ints section")
            for ((rawK, v) in rawInts) {
                val k = rawK.toString()
                if (PrivacyRules.isIntKey(k) && v is Long) {
                    val clamped = v.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                    ints[k] = Rules.clampInt(k, clamped)
                } else {
                    skipped++
                }
            }
        }
        if (legacyDocked) {
            flags["glass_bottom_bar_floating"] = true
            if (!ints.containsKey("glass_bar_style")) ints["glass_bar_style"] = 1
        }
        if (flags.isEmpty() && ints.isEmpty()) throw IllegalArgumentException("No valid settings found")
        return Result(flags, ints, skipped)
    }

    private class Parser(private val s: String) {
        private var i = if (s.isNotEmpty() && s[0] == '\uFEFF') 1 else 0
        private var depth = 0

        fun eof(): Boolean = i >= s.length

        fun skipWs() {
            while (i < s.length) {
                val c = s[i]
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') i++ else break
            }
        }

        fun parseValue(): Any? {
            if (++depth > 8) throw IllegalArgumentException("Nesting too deep")
            try {
                skipWs()
                if (eof()) throw IllegalArgumentException("Unexpected end")
                return when (val c = s[i]) {
                    '{' -> parseObject()
                    '"' -> parseString()
                    't' -> expectLiteral("true", true)
                    'f' -> expectLiteral("false", false)
                    'n' -> expectLiteral("null", null)
                    '-', in '0'..'9' -> parseLong()
                    else -> throw IllegalArgumentException("Unexpected token")
                }
            } finally {
                depth--
            }
        }

        private fun expectLiteral(lit: String, value: Any?): Any? {
            if (!s.startsWith(lit, i)) throw IllegalArgumentException("Bad literal")
            i += lit.length
            return value
        }

        private fun parseString(): String {
            if (s[i++] != '"') throw IllegalArgumentException("Expected quote")
            val out = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                if (c == '"') return out.toString()
                if (c == '\\') {
                    if (eof()) throw IllegalArgumentException("Bad escape")
                    when (val esc = s[i++]) {
                        '"', '\\', '/' -> out.append(esc)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (i + 4 > s.length) throw IllegalArgumentException("Bad unicode")
                            var code = 0
                            for (k in 0 until 4) {
                                val digit = hexValue(s[i + k])
                                if (digit < 0) throw IllegalArgumentException("Bad unicode")
                                code = (code shl 4) or digit
                            }
                            out.append(code.toChar())
                            i += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape")
                    }
                } else {
                    if (c.code < 0x20) throw IllegalArgumentException("Control character")
                    out.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun hexValue(c: Char): Int = when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> c - 'a' + 10
            in 'A'..'F' -> c - 'A' + 10
            else -> -1
        }

        private fun parseLong(): Long {
            val start = i
            if (s[i] == '-') i++
            var digits = 0
            while (i < s.length && s[i] in '0'..'9') {
                i++
                digits++
            }
            if (digits == 0) throw IllegalArgumentException("Invalid number")
            if (i < s.length && (s[i] == '.' || s[i] == 'e' || s[i] == 'E')) {
                throw IllegalArgumentException("Float not supported")
            }
            return try {
                s.substring(start, i).toLong()
            } catch (_: NumberFormatException) {
                throw IllegalArgumentException("Number overflow")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            i++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (!eof() && s[i] == '}') {
                i++
                return map
            }
            while (true) {
                skipWs()
                if (eof() || s[i] != '"') throw IllegalArgumentException("Expected key")
                val key = parseString()
                skipWs()
                if (eof() || s[i++] != ':') throw IllegalArgumentException("Expected colon")
                map[key] = parseValue()
                skipWs()
                if (eof()) throw IllegalArgumentException("Unterminated object")
                val next = s[i++]
                if (next == '}') return map
                if (next != ',') throw IllegalArgumentException("Expected comma")
            }
        }
    }
}
