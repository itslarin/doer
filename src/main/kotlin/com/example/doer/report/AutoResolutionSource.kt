package com.example.doer.report

import com.example.doer.shared.AccountId
/**
 * Наблюдаемая доля сигналов, разрешённых автоматически без оператора
 * (`REQ-REPORT-001`, `ADR-0028`). Территория `CAP-INTAKE` (`Q-0007`); в текущем контуре
 * источник отсутствует и в отчёте `autoResolutionShare = null`, не `0`.
 */
fun interface AutoResolutionSource {
    fun share(accountId: AccountId, period: ReportPeriod): java.math.BigDecimal?
}
