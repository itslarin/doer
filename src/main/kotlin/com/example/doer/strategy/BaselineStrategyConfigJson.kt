package com.example.doer.strategy

import com.example.doer.shared.AccountId
import com.example.doer.shared.BookmakerId
import java.math.BigDecimal

/**
 * Детерминированный JSON-кодек конфигурации baseline-стратегии
 * `strategy-config-v1` по контракту `design/strategy-config.schema.json`
 * (`REQ-STRATEGY-004`, `ADR-0030`).
 *
 * Схема не содержит `produces_evidence`: при декодировании флаг всегда берётся
 * из реализации (`true`); лишние/недостающие поля отклоняются.
 */
object BaselineStrategyConfigJson {
    private const val DECIMAL = "^-?[0-9]+(\\.[0-9]+)?$"
    private val DECIMAL_REGEX = Regex(DECIMAL)

    private val ROOT_KEYS = setOf("schema_version", "account_id", "descriptor", "params")
    private val DESCRIPTOR_KEYS = setOf("name", "version")
    private val PARAM_KEYS = setOf(
        "elo_initial_rating",
        "elo_k_factor",
        "elo_home_advantage",
        "form_window",
        "form_weight",
        "rest_days_cap",
        "rest_weight",
        "draw_probability",
        "min_edge",
        "quote_bookmaker",
    )

    fun encode(config: BaselineStrategyConfig): String = render(config.toJson())

    fun decode(json: String): BaselineStrategyConfig {
        val root = Parser(json).parse().obj()
        requireExactKeys(root, ROOT_KEYS, "корень конфигурации")
        require(root.str("schema_version") == BaselineStrategyConfig.SCHEMA_VERSION) {
            "schema_version должен быть ${BaselineStrategyConfig.SCHEMA_VERSION}"
        }
        val descriptorMap = root.obj("descriptor")
        requireExactKeys(descriptorMap, DESCRIPTOR_KEYS, "descriptor")
        val descriptor = StrategyDescriptor(
            name = descriptorMap.str("name"),
            version = descriptorMap.str("version"),
            producesEvidence = true,
        )
        val paramsMap = root.obj("params")
        requireExactKeys(paramsMap, PARAM_KEYS, "params")
        val params = BaselineStrategyParams(
            eloInitialRating = paramsMap.decimal("elo_initial_rating"),
            eloKFactor = paramsMap.decimal("elo_k_factor"),
            eloHomeAdvantage = paramsMap.decimal("elo_home_advantage"),
            formWindow = paramsMap.int("form_window"),
            formWeight = paramsMap.decimal("form_weight"),
            restDaysCap = paramsMap.int("rest_days_cap"),
            restWeight = paramsMap.decimal("rest_weight"),
            drawProbability = paramsMap.decimal("draw_probability"),
            minEdge = paramsMap.decimal("min_edge"),
            quoteBookmaker = BookmakerId(paramsMap.str("quote_bookmaker")),
        )
        return BaselineStrategyConfig(
            schemaVersion = root.str("schema_version"),
            accountId = AccountId(root.str("account_id")),
            descriptor = descriptor,
            params = params,
        )
    }

    private fun BaselineStrategyConfig.toJson(): Json.Obj = obj(
        "schema_version" to Json.Str(schemaVersion),
        "account_id" to Json.Str(accountId.value),
        "descriptor" to obj(
            "name" to Json.Str(descriptor.name),
            "version" to Json.Str(descriptor.version),
        ),
        "params" to obj(
            "elo_initial_rating" to decimal(params.eloInitialRating),
            "elo_k_factor" to decimal(params.eloKFactor),
            "elo_home_advantage" to decimal(params.eloHomeAdvantage),
            "form_window" to Json.Num(params.formWindow.toLong()),
            "form_weight" to decimal(params.formWeight),
            "rest_days_cap" to Json.Num(params.restDaysCap.toLong()),
            "rest_weight" to decimal(params.restWeight),
            "draw_probability" to decimal(params.drawProbability),
            "min_edge" to decimal(params.minEdge),
            "quote_bookmaker" to Json.Str(params.quoteBookmaker.value),
        ),
    )

    private fun requireExactKeys(map: Map<String, Any?>, expected: Set<String>, label: String) {
        val extra = map.keys - expected
        val missing = expected - map.keys
        require(extra.isEmpty()) { "$label: лишние поля $extra" }
        require(missing.isEmpty()) { "$label: не хватает полей $missing" }
    }

    private fun decimal(value: BigDecimal): Json.Str = Json.Str(value.toPlainString())

    private fun obj(vararg entries: Pair<String, Json>): Json.Obj = Json.Obj(entries.toList())

    private fun Map<String, Any?>.str(key: String): String =
        this[key] as? String ?: throw IllegalArgumentException("ожидалась строка '$key'")

    private fun Map<String, Any?>.obj(key: String): Map<String, Any?> = this[key].obj()

    private fun Map<String, Any?>.decimal(key: String): BigDecimal {
        val value = str(key)
        require(DECIMAL_REGEX.matches(value)) { "поле '$key' должно быть decimal-строкой: $value" }
        return BigDecimal(value)
    }

    private fun Map<String, Any?>.int(key: String): Int =
        (this[key] as? Number)?.toLong()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
            ?: throw IllegalArgumentException("ожидалось целое '$key'")

    private fun Any?.obj(): Map<String, Any?> =
        @Suppress("UNCHECKED_CAST")
        (this as? Map<String, Any?>) ?: throw IllegalArgumentException("ожидался объект")

    private sealed interface Json {
        data class Obj(val entries: List<Pair<String, Json>>) : Json
        data class Str(val value: String) : Json
        data class Num(val value: Long) : Json
    }

    private fun render(value: Json, level: Int = 0): String = when (value) {
        is Json.Obj -> if (value.entries.isEmpty()) {
            "{}"
        } else {
            val pad = indent(level + 1)
            value.entries.joinToString(",\n", prefix = "{\n", postfix = "\n${indent(level)}}") { (key, item) ->
                "$pad${quote(key)}: ${render(item, level + 1)}"
            }
        }

        is Json.Str -> quote(value.value)
        is Json.Num -> value.value.toString()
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
