package com.example.doer.control.internal.domain

import com.example.doer.risk.RiskConstitution
import java.math.BigDecimal

enum class ConfigChange { TIGHTENING, LOOSENING, MIXED }

/**
 * Классификация изменения `RiskConstitution` относительно активной версии
 * (REQ-CONTROL-002, ADR-0004, ADR-0027): чистое ужесточение — мгновенно, чистое
 * ослабление — с задержкой, смешанное/несравнимое — отказ `MIXED_CONFIG_CHANGE`.
 * Первая версия конституции — ужесточение (мгновенно).
 */
object ConfigChangeClassifier {
    fun classifyRiskConstitution(previous: RiskConstitution?, next: RiskConstitution): ConfigChange {
        if (previous == null) return ConfigChange.TIGHTENING
        var stricter = false
        var looser = false
        var mixed = false

        fun upperBound(previousValue: BigDecimal, nextValue: BigDecimal) {
            val cmp = nextValue.compareTo(previousValue)
            when {
                cmp < 0 -> stricter = true
                cmp > 0 -> looser = true
            }
        }

        fun allowedSet(previousSet: Set<*>, nextSet: Set<*>) {
            when {
                nextSet == previousSet -> Unit
                previousSet.containsAll(nextSet) -> stricter = true
                nextSet.containsAll(previousSet) -> looser = true
                else -> mixed = true
            }
        }

        upperBound(previous.maxStakeFractionOfAvailable, next.maxStakeFractionOfAvailable)
        upperBound(previous.maxEventExposureFraction, next.maxEventExposureFraction)
        upperBound(previous.maxDrawdownFraction, next.maxDrawdownFraction)
        upperBound(BigDecimal(previous.maxConcurrentOrders), BigDecimal(next.maxConcurrentOrders))
        allowedSet(previous.allowedVenues, next.allowedVenues)
        allowedSet(previous.allowedMarkets, next.allowedMarkets)

        return when {
            mixed || (stricter && looser) -> ConfigChange.MIXED
            looser -> ConfigChange.LOOSENING
            else -> ConfigChange.TIGHTENING
        }
    }
}
