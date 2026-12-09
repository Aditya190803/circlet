package app.circlet.data.codec

/** Sentinel for an explicit JSON `null` value, matching `org.json.JSONObject.NULL`. */
internal object JsonNull

internal class JsonException(message: String) : IllegalArgumentException(message)

/**
 * Minimal RFC-8259 JSON object DOM for multiplatform codecs and Firebase REST payloads.
 * Preserves insertion order and mirrors `org.json.JSONObject` semantics so stored payloads
 * remain identical across Android and iOS.
 */
internal class JsonObj private constructor(
    private val map: LinkedHashMap<String, Any>,
) {
    constructor() : this(LinkedHashMap())

    fun put(key: String, value: Any?): JsonObj {
        if (value == null) {
            map.remove(key)
        } else {
            if (value is Double && !value.isFinite()) throw JsonException("Non-finite double for key $key")
            if (value is Float && !value.isFinite()) throw JsonException("Non-finite float for key $key")
            map[key] = value
        }
        return this
    }

    fun has(key: String): Boolean = map.containsKey(key)

    fun isNull(key: String): Boolean = !map.containsKey(key) || map[key] === JsonNull

    fun keys(): Set<String> = map.keys

    fun getString(key: String): String {
        val value = requireValue(key)
        return value as? String ?: value.toString()
    }

    fun optString(key: String, fallback: String = ""): String {
        val value = map[key]
        if (value == null || value === JsonNull) return fallback
        return value as? String ?: value.toString()
    }

    fun getInt(key: String): Int = toInt(requireValue(key), key)

    fun optInt(key: String, fallback: Int = 0): Int {
        val value = map[key]
        if (value == null || value === JsonNull) return fallback
        return runCatching { toInt(value, key) }.getOrDefault(fallback)
    }

    fun getLong(key: String): Long = toLong(requireValue(key), key)

    fun optLong(key: String, fallback: Long = 0L): Long {
        val value = map[key]
        if (value == null || value === JsonNull) return fallback
        return runCatching { toLong(value, key) }.getOrDefault(fallback)
    }

    fun getDouble(key: String): Double = toDouble(requireValue(key), key)

    fun getBoolean(key: String): Boolean {
        val value = requireValue(key)
        return value as? Boolean ?: throw JsonException("Expected boolean for key $key")
    }

    fun getObj(key: String): JsonObj {
        val value = requireValue(key)
        return value as? JsonObj ?: throw JsonException("Expected object for key $key")
    }

    fun optObj(key: String): JsonObj? = map[key] as? JsonObj

    fun getArr(key: String): JsonArr {
        val value = requireValue(key)
        return value as? JsonArr ?: throw JsonException("Expected array for key $key")
    }

    override fun toString(): String = buildString { writeValue(this, this@JsonObj) }

    private fun requireValue(key: String): Any {
        val value = map[key]
        if (value == null || value === JsonNull) throw JsonException("Missing or null key $key")
        return value
    }

    internal fun entries(): Set<Map.Entry<String, Any>> = map.entries

    companion object {
        fun parse(text: String): JsonObj {
            val value = JsonParser(text).parseRoot()
            return value as? JsonObj ?: throw JsonException("Expected JSON object")
        }

        fun quote(value: String): String = buildString(value.length + 2) { writeString(this, value) }
    }
}

internal class JsonArr private constructor(
    private val items: ArrayList<Any>,
) {
    constructor() : this(ArrayList())

    val length: Int get() = items.size

    fun put(value: Any?): JsonArr {
        if (value == null) {
            items.add(JsonNull)
        } else {
            if (value is Double && !value.isFinite()) throw JsonException("Non-finite double in array")
            if (value is Float && !value.isFinite()) throw JsonException("Non-finite float in array")
            items.add(value)
        }
        return this
    }

    fun isNull(index: Int): Boolean = items[index] === JsonNull

    fun getString(index: Int): String {
        val value = requireAt(index)
        return value as? String ?: value.toString()
    }

    fun getInt(index: Int): Int = toInt(requireAt(index), "[$index]")

    fun getObj(index: Int): JsonObj {
        val value = requireAt(index)
        return value as? JsonObj ?: throw JsonException("Expected object at [$index]")
    }

    internal fun rawItems(): List<Any> = items

    override fun toString(): String = buildString { writeValue(this, this@JsonArr) }

    private fun requireAt(index: Int): Any {
        val value = items[index]
        if (value === JsonNull) throw JsonException("Null element at [$index]")
        return value
    }

    companion object {
        fun parse(text: String): JsonArr {
            val value = JsonParser(text).parseRoot()
            return value as? JsonArr ?: throw JsonException("Expected JSON array")
        }
    }
}

private fun toInt(value: Any, label: String): Int = when (value) {
    is Int -> value
    is Long -> value.toInt()
    is Double -> value.toInt()
    is Float -> value.toInt()
    is String -> value.toIntOrNull() ?: value.toDoubleOrNull()?.toInt() ?: throw JsonException("Not an int: $label")
    else -> throw JsonException("Not an int: $label")
}

private fun toLong(value: Any, label: String): Long = when (value) {
    is Long -> value
    is Int -> value.toLong()
    is Double -> value.toLong()
    is Float -> value.toLong()
    is String -> value.toLongOrNull() ?: value.toDoubleOrNull()?.toLong() ?: throw JsonException("Not a long: $label")
    else -> throw JsonException("Not a long: $label")
}

private fun toDouble(value: Any, label: String): Double = when (value) {
    is Double -> value
    is Float -> value.toDouble()
    is Long -> value.toDouble()
    is Int -> value.toDouble()
    is String -> value.toDoubleOrNull() ?: throw JsonException("Not a double: $label")
    else -> throw JsonException("Not a double: $label")
}

private fun writeValue(out: StringBuilder, value: Any) {
    when (value) {
        JsonNull -> out.append("null")
        is Boolean -> out.append(if (value) "true" else "false")
        is Int -> out.append(value)
        is Long -> out.append(value)
        is Double -> out.append(value)
        is Float -> out.append(value)
        is String -> writeString(out, value)
        is JsonObj -> {
            out.append('{')
            var first = true
            for ((k, v) in value.entries()) {
                if (!first) out.append(',')
                first = false
                writeString(out, k)
                out.append(':')
                writeValue(out, v)
            }
            out.append('}')
        }
        is JsonArr -> {
            out.append('[')
            val list = value.rawItems()
            for (i in list.indices) {
                if (i > 0) out.append(',')
                writeValue(out, list[i])
            }
            out.append(']')
        }
        else -> writeString(out, value.toString())
    }
}

private fun writeString(out: StringBuilder, text: String) {
    out.append('"')
    for (c in text) {
        when (c) {
            '"' -> out.append("\\\"")
            '\\' -> out.append("\\\\")
            '\b' -> out.append("\\b")
            '\u000C' -> out.append("\\f")
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\t' -> out.append("\\t")
            else -> if (c.code < 0x20) {
                val hex = c.code.toString(16).padStart(4, '0')
                out.append("\\u").append(hex)
            } else {
                out.append(c)
            }
        }
    }
    out.append('"')
}

private class JsonParser(private val text: String) {
    private var pos = 0

    fun parseRoot(): Any {
        skipWs()
        val value = parseValue()
        skipWs()
        if (pos != text.length) throw JsonException("Unexpected trailing characters at $pos")
        return value
    }

    private fun parseValue(): Any {
        skipWs()
        if (pos >= text.length) throw JsonException("Unexpected end of JSON")
        return when (text[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", JsonNull)
            '-', in '0'..'9' -> parseNumber()
            else -> throw JsonException("Unexpected character '${text[pos]}' at $pos")
        }
    }

    private fun parseObject(): JsonObj {
        pos++ // '{'
        val obj = JsonObj()
        skipWs()
        if (pos < text.length && text[pos] == '}') {
            pos++
            return obj
        }
        while (true) {
            skipWs()
            if (pos >= text.length || text[pos] != '"') throw JsonException("Expected object key at $pos")
            val key = parseString()
            skipWs()
            if (pos >= text.length || text[pos] != ':') throw JsonException("Expected ':' at $pos")
            pos++
            val value = parseValue()
            obj.put(key, value)
            skipWs()
            if (pos >= text.length) throw JsonException("Unterminated object")
            when (text[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return obj
                }
                else -> throw JsonException("Expected ',' or '}' at $pos")
            }
        }
    }

    private fun parseArray(): JsonArr {
        pos++ // '['
        val arr = JsonArr()
        skipWs()
        if (pos < text.length && text[pos] == ']') {
            pos++
            return arr
        }
        while (true) {
            arr.put(parseValue())
            skipWs()
            if (pos >= text.length) throw JsonException("Unterminated array")
            when (text[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return arr
                }
                else -> throw JsonException("Expected ',' or ']' at $pos")
            }
        }
    }

    private fun parseString(): String {
        pos++ // '"'
        val out = StringBuilder()
        while (pos < text.length) {
            val c = text[pos++]
            when (c) {
                '"' -> return out.toString()
                '\\' -> {
                    if (pos >= text.length) throw JsonException("Unterminated escape")
                    when (val esc = text[pos++]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (pos + 4 > text.length) throw JsonException("Truncated unicode escape")
                            val code = text.substring(pos, pos + 4).toIntOrNull(16)
                                ?: throw JsonException("Invalid unicode escape at $pos")
                            out.append(code.toChar())
                            pos += 4
                        }
                        else -> throw JsonException("Invalid escape '\\$esc'")
                    }
                }
                else -> {
                    if (c.code < 0x20) throw JsonException("Unescaped control character at ${pos - 1}")
                    out.append(c)
                }
            }
        }
        throw JsonException("Unterminated string")
    }

    private fun parseNumber(): Any {
        val start = pos
        if (text[pos] == '-') pos++
        if (pos >= text.length) throw JsonException("Invalid number at $start")
        if (text[pos] == '0') {
            pos++
        } else if (text[pos] in '1'..'9') {
            while (pos < text.length && text[pos] in '0'..'9') pos++
        } else {
            throw JsonException("Invalid number at $start")
        }
        var isFloat = false
        if (pos < text.length && text[pos] == '.') {
            isFloat = true
            pos++
            if (pos >= text.length || text[pos] !in '0'..'9') throw JsonException("Invalid fraction at $pos")
            while (pos < text.length && text[pos] in '0'..'9') pos++
        }
        if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
            if (pos >= text.length || text[pos] !in '0'..'9') throw JsonException("Invalid exponent at $pos")
            while (pos < text.length && text[pos] in '0'..'9') pos++
        }
        val slice = text.substring(start, pos)
        if (!isFloat) {
            slice.toLongOrNull()?.let { return it }
        }
        return slice.toDoubleOrNull()?.takeIf { it.isFinite() } ?: throw JsonException("Invalid number '$slice'")
    }

    private fun parseLiteral(expected: String, result: Any): Any {
        if (!text.startsWith(expected, pos)) throw JsonException("Expected '$expected' at $pos")
        pos += expected.length
        return result
    }

    private fun skipWs() {
        while (pos < text.length) {
            when (text[pos]) {
                ' ', '\t', '\r', '\n' -> pos++
                else -> return
            }
        }
    }
}
