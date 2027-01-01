// src/main/kotlin/com/example/doer/strategy/StrategyPort.kt
package com.example.doer.strategy

import com.example.doer.shared.Assessment
import com.example.doer.shared.FixtureId
import com.example.doer.shared.football.Quote
import java.time.Instant

/**
 * Идентификация стратегии. Нужна для атрибуции track record и для привязки
 * сертификата допуска (ADR-0007).
 *
 * [producesEvidence] = false означает, что результаты прогонов этой стратегии
 * не являются доказательством преимущества. Отчёт обязан помечать их явно.
 * Заглушка MVP живёт именно с этим флагом.
 */
data class StrategyDescriptor(
    val name: String,
    val version: String,
    val producesEvidence: Boolean,
)

/**
 * Оценка ценности. Отвечает на вопрос «ставить или нет», не «сколько».
 *
 * В контракт намеренно не переданы результаты матчей: стратегия не должна иметь
 * физической возможности заглянуть в исход. Котировки приходят уже отфильтрованными
 * по point-in-time (REQ-FEED-005), [asOf] передаётся для аудита и воспроизводимости.
 *
 * Композиция экспрессов из нескольких сигналов — отдельная ответственность,
 * появится в MVP-2 вместе с intake. В MVP одна оценка = одна нога.
 */
interface StrategyPort {
    val descriptor: StrategyDescriptor

    fun assess(fixtureId: FixtureId, quotes: List<Quote>, asOf: Instant): Assessment?
}