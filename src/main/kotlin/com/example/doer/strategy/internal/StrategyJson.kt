package com.example.doer.strategy.internal

import java.math.BigDecimal

/** Внутренний JSON-парсер/рендерер для детерминированных конфигураций стратегий. */
internal object StrategyJson {
    private val DECIMAL_REGEX = Regex("^-?[0-9]+(\\.[0-9]+)?$")

    sealed interface Value {
        data class Obj(val entries: List<Pair<String, Value>>) : Value
        data class Str(val value: String) : Value
        data class Num(val value: Long) : Value
    }

    fun obj(vararg entries: Pair<String, Value>): Value.Obj = Value.Obj(entries.toList())

    fun str(value: String): Value = Value.Str(value)

    fun num(value: Long): Value = Value.Num(value)

    fun decimal(value: BigDecimal): Value = Value.Str(value.toPlainString())

    fun isDecimal(value: String): Boolean = DECIMAL_REGEX.matches(value)

    fun parseObject(json: String): Map<String, Any?> {
        val root = Parser(json).parse()
        @Suppress("UNCHECKED_CAST")
        return root as? Map<String, Any?> ?: throw IllegalArgumentException("ожидался объект")
    }

    fun render(value: Value, level: Int = 0): String = when (value) {
        is Value.Obj -> if (value.entries.isEmpty()) {
            "{}"
        } else {
            val pad = indent(level + 1)
            value.entries.joinToString(",\n", prefix = "{\n", postfix = "\n${indent(level)}}") { (key, item) ->
                "$pad${quote(key)}: ${render(item, level + 1)}"
            }
        }

        is Value.Str -> quote(value.value)
        is Value.Num -> value.value.toString()
    }

    private fun indent(level: Int): String = "  ".repeat(level)

    private fun quote(value: String): String = buildString {
        append('"')
        for (char in value) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    private class Parser(private val text: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = value()
            skipWhitespace()
            require(pos == text.length) { "лишние символы в JSON на позиции $pos" }
            return value
        }

        private fun value(): Any? {
            skipWhitespace()
            require(pos < text.length) { "неожиданный конец JSON" }
            return when (val char = text[pos]) {
                '{' -> objectValue()
                '[' -> arrayValue()
                '"' -> stringValue()
                else -> if (char == '-' || char in '0'..'9') numberValue() else error("неожиданный символ '$char' на позиции $pos")
            }
        }

        private fun objectValue(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val result = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = stringValue()
                skipWhitespace()
                expect(':')
                result[key] = value()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return result
                    }

                    else -> error("ожидалась ',' или '}' на позиции $pos")
                }
            }
        }

        private fun arrayValue(): List<Any?> {
            expect('[')
            skipWhitespace()
            val result = mutableListOf<Any?>()
            if (peek() == ']') {
                pos++
                return result
            }
            while (true) {
                result += value()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return result
                    }

                    else -> error("ожидалась ',' или ']' на позиции $pos")
                }
            }
        }

        private fun stringValue(): String {
            expect('"')
            val result = StringBuilder()
            while (pos < text.length) {
                val char = text[pos++]
                when (char) {
                    '"' -> return result.toString()
                    '\\' -> {
                        require(pos < text.length) { "обрыв escape-последовательности" }
                        when (val escaped = text[pos++]) {
                            '"' -> result.append('"')
                            '\\' -> result.append('\\')
                            '/' -> result.append('/')
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                require(pos + 4 <= text.length) { "обрыв \\u escape" }
                                result.append(text.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }

                            else -> error("неизвестный escape '\\$escaped'")
                        }
                    }

                    else -> result.append(char)
                }
            }
            error("незакрытая строка")
        }

        private fun numberValue(): Long {
            val start = pos
            if (peek() == '-') pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
            require(pos > start) { "пустое число на позиции $start" }
            return text.substring(start, pos).toLong()
        }

        private fun expect(char: Char) {
            require(pos < text.length && text[pos] == char) { "ожидалось '$char' на позиции $pos" }
            pos++
        }

        private fun peek(): Char? = if (pos < text.length) text[pos] else null

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }
}

internal fun requireExactJsonKeys(map: Map<String, Any?>, expected: Set<String>, label: String) {
    val extra = map.keys - expected
    val missing = expected - map.keys
    require(extra.isEmpty()) { "$label: лишние поля $extra" }
    require(missing.isEmpty()) { "$label: не хватает полей $missing" }
}

internal fun Map<String, Any?>.jsonStr(key: String): String =
    this[key] as? String ?: throw IllegalArgumentException("ожидалась строка '$key'")

internal fun Map<String, Any?>.jsonObj(key: String): Map<String, Any?> =
    @Suppress("UNCHECKED_CAST")
    (this[key] as? Map<String, Any?>) ?: throw IllegalArgumentException("ожидался объект '$key'")

internal fun Map<String, Any?>.jsonDecimal(key: String): BigDecimal {
    val value = jsonStr(key)
    require(StrategyJson.isDecimal(value)) { "поле '$key' должно быть decimal-строкой: $value" }
    return BigDecimal(value)
}

internal fun Map<String, Any?>.jsonInt(key: String): Int =
    (this[key] as? Number)?.toLong()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
        ?: throw IllegalArgumentException("ожидалось целое '$key'")
