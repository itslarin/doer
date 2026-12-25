package com.example.doer.risk

import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleIntent

/**
 * Конституция лимитов счёта (ADR-0017, ADR-0027). Применяется поверх любой политики
 * сайзинга (ADR-0007): политика предлагает размер, конституция обрезает или отказывает.
 *
 * Семантических запретов не содержит — только количественные потолки (ADR-0009).
 * «Противоположные ставки» здесь не запрещаются: их обнаруживает detector, решение
 * принимает политика, конституция считает числа.
 *
 * Решение по счёту использует только конституцию и проекции (`RiskContext`) этого
 * счёта; лимиты и экспозиция других счетов на вердикт не влияют. Версия нужна для
 * привязки сертификата допуска: сертификат действителен только для тройки (версия
 * политики, версия конституции, размер банкролла) этого счёта (ADR-0020).
 *
 * ВАЖНО: [decide] чистая, без побочных эффектов. Проверка available и резервирование
 * обязаны выполняться одной транзакцией на уровне application-сервиса (Q-0022, ADR-0025).
 */
interface RiskPort {
    fun constitutionVersion(accountId: AccountId): String

    /** [context] — проекции счёта [BundleIntent.accountId] под локом его якоря. */
    fun decide(intent: BundleIntent, context: RiskContext): BundleDecision
}
