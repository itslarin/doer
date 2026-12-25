package com.example.doer.control.domain

import com.example.doer.control.AccountOpening
import com.example.doer.control.AccountStop
import com.example.doer.control.BarrierConfig
import com.example.doer.control.BarrierProfile
import com.example.doer.control.ControlReject
import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import java.time.Duration
import java.time.Instant

sealed interface OpeningDecision {
    /** Открытие допустимо; ссылка на связанный остановленный/исчерпанный счёт для журнала. */
    data class Allowed(val relatedStoppedAccountId: AccountId?) : OpeningDecision
    data class Rejected(val code: ControlReject, val detail: String? = null) : OpeningDecision
}

/**
 * Чистая проверка барьеров открытия до genesis (ADR-0023, REQ-CONTROL-005).
 *
 * Проверяются право `ACCOUNT_OPEN`, параметры холодной конфигурации (в live
 * незаданный параметр — отказ, в paper незаданные пропускаются) и сами барьеры:
 * лимит открытий за окно, минимальный интервал, задержка после останова/исчерпания,
 * минимальный стартовый капитал. Порядок: отказ на первом нарушении, без побочных
 * эффектов. Холодное состояние — граница вызова (отдельная cold-операция), его
 * детектор ждёт Q-0011 и здесь не выдумывается.
 */
object OpeningBarriers {
    fun check(
        hasOpenRight: Boolean,
        genesisAmount: Money,
        config: BarrierConfig,
        profile: BarrierProfile,
        now: Instant,
        actorOpenings: List<AccountOpening>,
        linkedStops: List<AccountStop>,
    ): OpeningDecision {
        if (!hasOpenRight) {
            return OpeningDecision.Rejected(ControlReject.OPEN_RIGHT_MISSING, "нет права ACCOUNT_OPEN")
        }
        val params = config.params
        if (profile == BarrierProfile.LIVE) {
            val missing = params.missing()
            if (missing.isNotEmpty()) {
                return OpeningDecision.Rejected(
                    ControlReject.BARRIER_CONFIG_INCOMPLETE,
                    "в live не заданы параметры барьеров: ${missing.joinToString()}",
                )
            }
        }
        params.maxOpenings?.let { max ->
            val window = checkNotNull(params.openingWindow)
            val from = now.minus(window)
            val count = actorOpenings.count { !it.openedAt.isBefore(from) && !it.openedAt.isAfter(now) }
            if (count >= max) {
                return OpeningDecision.Rejected(
                    ControlReject.OPEN_LIMIT_EXCEEDED,
                    "открытий за окно: $count, лимит $max",
                )
            }
        }
        params.minInterval?.let { minInterval ->
            val last = actorOpenings.maxByOrNull { it.openedAt }
            if (last != null && Duration.between(last.openedAt, now) < minInterval) {
                return OpeningDecision.Rejected(
                    ControlReject.OPEN_INTERVAL_TOO_SHORT,
                    "с последнего открытия прошло меньше $minInterval",
                )
            }
        }
        params.postStopDelay?.let { delay ->
            val blocking = linkedStops.filter { Duration.between(it.stoppedAt, now) < delay }
            val latest = blocking.maxByOrNull { it.stoppedAt }
            if (latest != null) {
                return OpeningDecision.Rejected(
                    ControlReject.POST_STOP_DELAY_ACTIVE,
                    "счёт ${latest.accountId.value} остановлен в пределах задержки $delay",
                )
            }
        }
        params.minGenesisAmount?.let { min ->
            if (genesisAmount < min) {
                return OpeningDecision.Rejected(
                    ControlReject.GENESIS_BELOW_MINIMUM,
                    "genesis ${genesisAmount.units} меньше минимума ${min.units}",
                )
            }
        }
        val related = linkedStops.maxByOrNull { it.stoppedAt }?.accountId
        return OpeningDecision.Allowed(related)
    }
}
