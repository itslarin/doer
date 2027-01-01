package com.example.doer.validate.internal.domain

import com.example.doer.risk.Stratum
import com.example.doer.shared.MarketKey
import java.math.BigDecimal
import java.util.TreeMap

/** Пул наблюдений: только справочный, никогда не основание допуска (REQ-VALIDATE-002). */
data class Pooled<T>(
    val observations: List<T>,
    val referenceOnly: Boolean = true,
)

/** Разбиение по стратам рынок × лига; пул отделён от страт допуска. */
data class StrataPartition<T>(
    val strata: Map<Stratum, List<T>>,
    val pool: Pooled<T>,
) {
    init {
        require(pool.referenceOnly) { "пул может быть только reference_only" }
    }

    /** Основание допуска — только страты; пул сюда не входит. */
    val admissionBasis: Map<Stratum, List<T>> get() = strata
}

data class HolmEntry(
    val stratum: Stratum,
    val pValue: BigDecimal,
    val adjustedPValue: BigDecimal,
    val rejected: Boolean,
)

data class HolmResult(
    val alpha: BigDecimal,
    val entries: List<HolmEntry>,
) {
    val rejectedStrata: Set<Stratum>
        get() = entries.filter { it.rejected }.map { it.stratum }.toSet()

    fun isRejected(stratum: Stratum): Boolean =
        entries.firstOrNull { it.stratum == stratum }?.rejected ?: false
}

/**
 * Стратификация рынок × лига и поправка Holm-Bonferroni на число страт (FWER).
 * Пул никогда не является основанием допуска; пул не участвует в Holm.
 */
object Strata {
    private val STRATUM_ORDER: Comparator<Stratum> =
        compareBy<Stratum>({ it.market.value }, { it.league })

    fun <T> partition(
        observations: List<T>,
        stratumOf: (T) -> Stratum,
    ): StrataPartition<T> {
        val grouped = TreeMap<Stratum, MutableList<T>>(STRATUM_ORDER)
        for (observation in observations) {
            grouped.getOrPut(stratumOf(observation)) { mutableListOf() } += observation
        }
        return StrataPartition(
            strata = grouped.mapValues { it.value.toList() },
            pool = Pooled(observations, referenceOnly = true),
        )
    }

    fun holmBonferroni(
        pValues: Map<Stratum, BigDecimal>,
        alpha: BigDecimal = BigDecimal("0.05"),
    ): HolmResult {
        require(alpha > BigDecimal.ZERO && alpha < BigDecimal.ONE) { "alpha должна быть в (0,1)" }
        pValues.forEach { (stratum, p) ->
            require(p >= BigDecimal.ZERO && p <= BigDecimal.ONE) {
                "p-значение страты $stratum вне [0,1]: $p"
            }
        }
        if (pValues.isEmpty()) return HolmResult(alpha, emptyList())

        val count = pValues.size
        val ordered = pValues.entries.sortedWith(
            compareBy<Map.Entry<Stratum, BigDecimal>>({ it.value }, { it.key.league }, { it.key.market.value }),
        )
        val adjusted = LinkedHashMap<Stratum, HolmEntry>()
        var runningMax = BigDecimal.ZERO
        ordered.forEachIndexed { index, (stratum, p) ->
            val factor = BigDecimal.valueOf((count - index).toLong())
            val raw = p.multiply(factor).min(BigDecimal.ONE)
            runningMax = runningMax.max(raw)
            adjusted[stratum] = HolmEntry(
                stratum = stratum,
                pValue = p,
                adjustedPValue = runningMax,
                rejected = runningMax <= alpha,
            )
        }
        return HolmResult(
            alpha = alpha,
            entries = adjusted.values.sortedWith(compareBy({ it.stratum.market.value }, { it.stratum.league })),
        )
    }

    /** Удобный конструктор страты для тестов и вызывающих. */
    fun stratum(market: MarketKey, league: String): Stratum = Stratum(market, league)
}