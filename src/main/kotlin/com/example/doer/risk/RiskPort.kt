// src/main/kotlin/com/example/doer/risk/RiskPort.kt
package com.example.doer.risk

import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.Money
import com.example.doer.shared.VenueId

/**
 * Конституция лимитов. Применяется поверх любой политики сайзинга (ADR-0007):
 * политика предлагает размер, конституция обрезает или отказывает.
 *
 * Семантических запретов не содержит — только количественные потолки (ADR-0009).
 * «Противоположные ставки» здесь не запрещаются: их обнаруживает detector,
 * решение принимает политика, конституция считает числа.
 *
 * Экспозицию читает из ledger самостоятельно, поэтому зависит от ledger-модуля.
 *
 * Версия нужна для привязки сертификата допуска: сертификат действителен только
 * для тройки (версия политики, версия конституции, размер банкролла).
 *
 * ВАЖНО: [decide] чистая, без побочных эффектов. Проверка available и резервирование
 * обязаны выполняться одной транзакцией на уровне application-сервиса, иначе два
 * параллельных сигнала израсходуют одни средства (Q-0022). В replay MVP
 * однопоточный, поэтому проблема не проявляется, но контракт это не решает.
 */
interface RiskPort {
    val constitutionVersion: String

    fun decide(intent: BundleIntent, available: Map<VenueId, Money>): BundleDecision
}