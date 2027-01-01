package com.example.doer.shared

import java.math.BigDecimal

/**
 * Спортивно-нейтральный канонический ключ рынка общего денежно-рискового контура
 * (`ADR-0047`, `Q-0053`, `openspec/schemas/market-key.schema.json`).
 *
 * Формат: `<sport>:<family>:<period>[:<params>]`. Синтаксис (нижний регистр,
 * сегменты через двоеточие, необязательный params без двоеточия) проверяется здесь;
 * допустимые значения `sport/family/period/params` определяет спортивный модуль.
 * Общий контур хранит, сравнивает и передаёт ключ без интерпретации спортивных
 * правил. Конкретный ключ ноги не содержит wildcard `*`; wildcard `*` в `params`
 * допустим только в `RiskConstitution.allowedMarkets` (семейство+период с любой
 * линией/параметрами).
 */
@JvmInline
value class MarketKey(val value: String) {
    init {
        require(ALLOWED_PATTERN.matches(value)) {
            "невалидный MarketKey: '$value' (ожидается <sport>:<family>:<period>[:<params>])"
        }
    }

    val segments: List<String> get() = value.split(':')

    val sport: String get() = segments[0]
    val family: String get() = segments[1]
    val period: String get() = segments[2]

    /** Параметры ключа (например, каноническая линия); `null`, если сегмента нет. */
    val params: String? get() = segments.getOrNull(3)

    val isWildcard: Boolean get() = params == "*"

    /**
     * Структурное совпадение конкретного ключа ноги с разрешённым ключом
     * конституции: sport/family/period равны, а params либо совпадают точно
     * (включая отсутствие), либо разрешённый ключ содержит wildcard `*`.
     */
    fun matchesAllowed(allowed: MarketKey): Boolean {
        require(!isWildcard) { "ключ ноги не может содержать wildcard '*': $value" }
        val a = allowed.segments
        val l = segments
        if (l.size < 3 || a.size < 3) return false
        if (l[0] != a[0] || l[1] != a[1] || l[2] != a[2]) return false
        return when {
            a.size >= 4 && a[3] == "*" -> true
            a.size == l.size -> a.drop(3) == l.drop(3)
            else -> false
        }
    }

    companion object {
        private const val SEGMENT = "[a-z0-9][a-z0-9-]*"
        private const val PARAM = "[-+]?[a-z0-9][a-z0-9._-]*"
        private val ALLOWED_PATTERN = Regex("^$SEGMENT:$SEGMENT:$SEGMENT(?::(?:\\*|$PARAM))?$")

        /** Проверяет, что ключ конкретный (без wildcard); иначе IllegalArgumentException. */
        fun concrete(value: String): MarketKey = MarketKey(value).also {
            require(!it.isWildcard) { "конкретный MarketKey не может содержать wildcard '*': $value" }
        }

        /** Каноническая запись линии/параметра: без хвостовых нулей и `-0`. */
        fun canonicalDecimal(value: BigDecimal): String {
            val normalized = if (value.signum() == 0) BigDecimal.ZERO else value.stripTrailingZeros()
            return normalized.toPlainString()
        }
    }
}

/** Футбольный слой: маппинг канонического `Market` в общий `MarketKey` на границе. */
fun Market.toMarketKey(): MarketKey = when (this) {
    Market.X1X2 -> MarketKey("football:1x2:ft")
    Market.OU_2_5 -> MarketKey("football:ou:ft:2.5")
}

/** Обратный футбольный маппинг на границе футбольных отчётов/калибровки. */
fun MarketKey.toFootballMarket(): Market? = when (value) {
    "football:1x2:ft" -> Market.X1X2
    "football:ou:ft:2.5" -> Market.OU_2_5
    else -> null
}
