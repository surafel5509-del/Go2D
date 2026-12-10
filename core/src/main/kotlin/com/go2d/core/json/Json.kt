package com.go2d.core.json

/**
 * Dependency-free JSON model, parser and writer used for all project data
 * (scenes, prefabs, projects, asset metadata, scripts). Supports UTF-8,
 * escapes, numbers, literals, arrays and objects.
 */
sealed class JsonValue {
    object Null : JsonValue()
    data class Bool(val value: Boolean) : JsonValue()
    data class Num(val value: Double) : JsonValue()
    data class Str(val value: String) : JsonValue()
    data class Arr(val items: MutableList<JsonValue> = ArrayList()) : JsonValue()
    data class Obj(val entries: LinkedHashMap<String, JsonValue> = LinkedHashMap()) : JsonValue()

    val isNull: Boolean get() = this is Null
    val isObj: Boolean get() = this is Obj
    val isArr: Boolean get() = this is Arr
    val isStr: Boolean get() = this is Str
    val isNum: Boolean get() = this is Num
    val isBool: Boolean get() = this is Bool

    fun asObject(): Obj? = this as? Obj
    fun asArray(): Arr? = this as? Arr
    fun asString(): String? = (this as? Str)?.value
    fun asDouble(): Double? = when (this) {
        is Num -> value
        is Str -> value.toDoubleOrNull()
        is Bool -> if (value) 1.0 else 0.0
        else -> null
    }

    fun asFloat(): Float? = asDouble()?.toFloat()
    fun asInt(): Int? = asDouble()?.toInt()
    fun asBoolean(): Boolean? = when (this) {
        is Bool -> value
        is Num -> value != 0.0
        is Str -> value.equals("true", true) || value == "1"
        else -> null
    }

    fun get(key: String): JsonValue? = (this as? Obj)?.entries?.get(key)
    fun get(index: Int): JsonValue? = (this as? Arr)?.items?.getOrNull(index)

    fun obj(key: String): Obj? = get(key) as? Obj
    fun arr(key: String): Arr? = get(key) as? Arr
    fun str(key: String): String? = get(key)?.asString()
    fun num(key: String): Double? = get(key)?.asDouble()
    fun int(key: String): Int? = get(key)?.asInt()
    fun bool(key: String): Boolean? = get(key)?.asBoolean()

    companion object {
        fun of(value: String): JsonValue = Str(value)
        fun of(value: Number): JsonValue = Num(value.toDouble())
        fun of(value: Boolean): JsonValue = Bool(value)
        fun of(vararg values: JsonValue): JsonValue = Arr(values.toMutableList())
        fun obj(block: Obj.() -> Unit): JsonValue = Obj().apply(block)
    }
}

object Json {
    const val VERSION = 1

    fun parse(text: String): JsonValue {
        val parser = Parser(text)
        parser.skipWhitespace()
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.eof()) throw JsonException("Trailing content at ${parser.position}")
        return value
    }

    fun parseObject(text: String): JsonValue.Obj {
        val v = parse(text)
        return v as? JsonValue.Obj ?: throw JsonException("Expected JSON object")
    }

    fun parseArray(text: String): JsonValue.Arr {
        val v = parse(text)
        return v as? JsonValue.Arr ?: throw JsonException("Expected JSON array")
    }

    fun tryParse(text: String): JsonValue? = try {
        parse(text)
    } catch (_: Throwable) {
        null
    }

    /** Compact writer. */
    fun stringify(value: JsonValue): String {
        val sb = StringBuilder(256)
        writeValue(value, sb)
        return sb.toString()
    }

    fun pretty(value: JsonValue, indent: String = "  "): String {
        val sb = StringBuilder(4096)
        writePretty(value, sb, indent, 0)
        return sb.toString()
    }

    fun write(value: JsonValue, sb: StringBuilder) = writeValue(value, sb)

    private fun writeValue(value: JsonValue, sb: StringBuilder) {
        when (value) {
            is JsonValue.Null -> sb.append("null")
            is JsonValue.Bool -> sb.append(if (value.value) "true" else "false")
            is JsonValue.Num -> sb.append(formatNumber(value.value))
            is JsonValue.Str -> writeString(value.value, sb)
            is JsonValue.Arr -> {
                sb.append('[')
                for (i in value.items.indices) {
                    if (i > 0) sb.append(',')
                    writeValue(value.items[i], sb)
                }
                sb.append(']')
            }
            is JsonValue.Obj -> {
                sb.append('{')
                var first = true
                for ((k, v) in value.entries) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(k, sb)
                    sb.append(':')
                    writeValue(v, sb)
                }
                sb.append('}')
            }
        }
    }

    private fun writePretty(value: JsonValue, sb: StringBuilder, indent: String, depth: Int) {
        val pad = indent.repeat(depth)
        val padInner = indent.repeat(depth + 1)
        when (value) {
            is JsonValue.Null -> sb.append("null")
            is JsonValue.Bool -> sb.append(if (value.value) "true" else "false")
            is JsonValue.Num -> sb.append(formatNumber(value.value))
            is JsonValue.Str -> writeString(value.value, sb)
            is JsonValue.Arr -> {
                if (value.items.isEmpty()) { sb.append("[]"); return }
                sb.append("[\n")
                for (i in value.items.indices) {
                    sb.append(padInner)
                    writePretty(value.items[i], sb, indent, depth + 1)
                    if (i < value.items.size - 1) sb.append(',')
                    sb.append('\n')
                }
                sb.append(pad).append(']')
            }
            is JsonValue.Obj -> {
                if (value.entries.isEmpty()) { sb.append("{}"); return }
                sb.append("{\n")
                var i = 0
                for ((k, v) in value.entries) {
                    sb.append(padInner)
                    writeString(k, sb)
                    sb.append(": ")
                    writePretty(v, sb, indent, depth + 1)
                    if (i < value.entries.size - 1) sb.append(',')
                    sb.append('\n')
                    i++
                }
                sb.append(pad).append('}')
            }
        }
    }

    private fun formatNumber(d: Double): String {
        if (d == d.toLong().toDouble()) return d.toLong().toString()
        return d.toString()
    }

    private fun writeString(s: String, sb: StringBuilder) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    class JsonException(message: String) : RuntimeException(message)

    private class Parser(private val text: String) {
        var position = 0

        fun eof(): Boolean = position >= text.length
        fun peek(): Char = if (eof()) '\u0000' else text[position]
        fun next(): Char = text[position++]

        fun skipWhitespace() {
            while (!eof()) {
                val c = text[position]
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') position++ else break
            }
        }

        fun parseValue(): JsonValue {
            skipWhitespace()
            if (eof()) throw JsonException("Unexpected end of input")
            return when (peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonValue.Str(parseString())
                't' -> parseLiteral("true", JsonValue.Bool(true))
                'f' -> parseLiteral("false", JsonValue.Bool(false))
                'n' -> parseLiteral("null", JsonValue.Null)
                else -> parseNumber()
            }
        }

        private fun parseObject(): JsonValue.Obj {
            expect('{')
            val obj = JsonValue.Obj()
            skipWhitespace()
            if (peek() == '}') { next(); return obj }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                obj.entries[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> next()
                    '}' -> { next(); break }
                    else -> throw JsonException("Expected ',' or '}' at $position")
                }
            }
            return obj
        }

        private fun parseArray(): JsonValue.Arr {
            expect('[')
            val arr = JsonValue.Arr()
            skipWhitespace()
            if (peek() == ']') { next(); return arr }
            while (true) {
                arr.items.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> next()
                    ']' -> { next(); break }
                    else -> throw JsonException("Expected ',' or ']' at $position")
                }
            }
            return arr
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (eof()) throw JsonException("Unterminated string")
                val c = next()
                if (c == '"') break
                if (c == '\\') {
                    when (val e = next()) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            val hex = text.substring(position, position + 4)
                            position += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> throw JsonException("Bad escape \\$e at $position")
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun parseNumber(): JsonValue {
            val start = position
            if (peek() == '-') position++
            while (!eof() && (peek().isDigit() || peek() == '.' || peek() == 'e' || peek() == 'E' || peek() == '+' || peek() == '-')) {
                position++
            }
            val token = text.substring(start, position)
            val d = token.toDoubleOrNull() ?: throw JsonException("Invalid number '$token' at $start")
            return JsonValue.Num(d)
        }

        private fun parseLiteral(literal: String, value: JsonValue): JsonValue {
            if (position + literal.length > text.length ||
                text.substring(position, position + literal.length) != literal
            ) throw JsonException("Invalid literal at $position")
            position += literal.length
            return value
        }

        private fun expect(c: Char) {
            if (eof() || next() != c) throw JsonException("Expected '$c' at ${position - 1}")
        }
    }
}

/** Convenience builders for object/array construction. */
fun jsonObject(vararg pairs: Pair<String, JsonValue>): JsonValue.Obj {
    val obj = JsonValue.Obj()
    for ((k, v) in pairs) obj.entries[k] = v
    return obj
}

fun jsonObject(build: JsonValue.Obj.() -> Unit): JsonValue.Obj = JsonValue.Obj().apply(build)

fun jsonArray(vararg values: JsonValue): JsonValue.Arr = JsonValue.Arr(values.toMutableList())

fun jsonArray(build: JsonValue.Arr.() -> Unit): JsonValue.Arr = JsonValue.Arr().apply(build)

fun JsonValue.Obj.put(key: String, value: JsonValue): JsonValue.Obj {
    entries[key] = value
    return this
}

fun JsonValue.Obj.put(key: String, value: String): JsonValue.Obj = put(key, JsonValue.Str(value))
fun JsonValue.Obj.put(key: String, value: Number): JsonValue.Obj = put(key, JsonValue.Num(value.toDouble()))
fun JsonValue.Obj.put(key: String, value: Boolean): JsonValue.Obj = put(key, JsonValue.Bool(value))
fun JsonValue.Obj.putArray(key: String, build: JsonValue.Arr.() -> Unit): JsonValue.Obj {
    entries[key] = JsonValue.Arr().apply(build)
    return this
}

fun JsonValue.Arr.add(value: JsonValue): JsonValue.Arr { items.add(value); return this }
fun JsonValue.Arr.add(value: String): JsonValue.Arr { items.add(JsonValue.Str(value)); return this }
fun JsonValue.Arr.add(value: Number): JsonValue.Arr { items.add(JsonValue.Num(value.toDouble())); return this }
fun JsonValue.Arr.add(value: Boolean): JsonValue.Arr { items.add(JsonValue.Bool(value)); return this }

/** Reads a float array from a JSON array. */
fun JsonValue.Arr.toFloatArray(): FloatArray {
    val out = FloatArray(items.size)
    for (i in items.indices) out[i] = items[i].asFloat() ?: 0f
    return out
}

fun JsonValue.Arr.toIntArray(): IntArray {
    val out = IntArray(items.size)
    for (i in items.indices) out[i] = items[i].asInt() ?: 0
    return out
}

fun JsonValue.Arr.toStringArray(): List<String> = items.mapNotNull { it.asString() }
