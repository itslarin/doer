package com.example.doer.risk

import com.example.doer.risk.internal.adapter.outbound.json.RiskConstitutionJsonCodec

/**
 * Публичный API-кодек контракта `RiskConstitution`
 * (`openspec/schemas/risk-constitution.schema.json`, `ADR-0027`).
 * Реализация — в `risk.internal.adapter.outbound.json`.
 */
object RiskConstitutionJson {
    fun encode(constitution: RiskConstitution): String = RiskConstitutionJsonCodec.encode(constitution)

    fun decode(json: String): RiskConstitution = RiskConstitutionJsonCodec.decode(json)
}
