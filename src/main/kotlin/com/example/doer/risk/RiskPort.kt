// src/main/kotlin/com/example/doer/risk/RiskPort.kt
package com.example.doer.risk

import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId

/**
 * Конституция лимитов счёта (ADR-0017). Применяется поверх любой политики сайзинга
 * (ADR-0007): политика предлагает размер, конституция обрезает или отказывает.
 *
 * Семантических запретов не содержит — только количественные потолки (ADR-0009).
 * «Противоположные ставки» здесь не запрещаются: их обнаруживает detector,
 * решение принимает политика, конституция считает числа.
 *
 * Экспозицию и Available гейт читает из ledger своего счёта, поэтому зависит от
 * ledger-модуля. Лимиты и экспозиция других счетов на вердикт не влияют.
 *
 * Версия нужна для привязки сертификата допуска: сертификат действителен только
 * для тройки (версия политики, версия конституции, размер банкролла) этого счёта.
 * Gate M1 и PolicyCertificate действуют на счёт (ADR-0020); допуск одного счёта
 * не переносится на другой.
 *
 * ВАЖНО: [decide] чистая, без побочных эффектов. Проверка available и резервирование
 * обязаны выполняться одной транзакцией на уровне application-сервиса, иначе два
 * параллельных сигнала израсходуют одни средства (Q-0022). В replay MVP
 * однопоточный, поэтому проблема не проявляется, но контракт это не решает.
 */
interface RiskPort {
    fun constitutionVersion(accountId: AccountId): String

    /** [available] — доступное по площадкам счёта [BundleIntent.accountId]. */
    fun decide(intent: BundleIntent, available: Map<VenueId, Money>): BundleDecision
}