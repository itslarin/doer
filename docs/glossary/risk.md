---
id: GLOSSARY-RISK
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [ADR-0001, ADR-0004, ADR-0007, ADR-0020, ADR-0027, ADR-0049]
open_questions: [Q-0014, Q-0015, Q-0058]
---

# Глоссарий: `CAP-RISK` (единый гейт риска)

| Термин (идентификатор) | Русский термин | Определение | Примеры значений |
|---|---|---|---|
| `RiskConstitution` | Конституция риска | Количественные потолки риска для каждого счёта с версиями (доля ставки от `Available`, экспозиция события, просадка, число ордеров, площадки/рынки); смысловых запретов не содержит; значения — параметры `Q-0014`, нет конституции — `CONSTITUTION_INCOMPLETE`; ужесточение мгновенно, ослабление — с задержкой (`ADR-0027`) | `allowed_venues = [venue-paper]`, `allowed_markets = [soccer:1x2:ft, basketball:spread:ft:*]`, `max_stake_fraction_of_available = 0.02`, `max_concurrent_orders = 5` |
| `PolicyCertificate` | Сертификат политики | Отчёт допуска, привязанный к тройке (версия политики, версия конституции, размер банкролла) конкретного счёта; сертификат одного счёта не действует для другого; активная проверка `CertificateAdmission` (`Admitted`/`CertificateMissing`/`CertificateStale`) (`ADR-0020`, `ADR-0027`) | счёт `acc-01`: политика v1, конституция v1, банкролл `100000`; `Admitted` или `CertificateStale` |
| `BetDecision` | Решение о ставке | Вердикт: размер ставки либо отказ с причиной. Единственное место, где возникает размер ставки | `Accepted` с размером ставки `1500`; `Rejected(code = STAKE_CAP)` |

## Где реализовано/обеспечено

- Модуль `risk`: `RiskPort`, `RiskModels`, `RiskConstitutionStore`,
  `PolicyContract`, `RiskConstitutionJson`, `minimalRiskGate(...)`,
  `accountRiskGate(...)`; единый `AccountRiskGate` и `AccountAdmissionService`.
- Доменный `BetDecision` в портах разложен на две стадии: `BundleIntent`/
  `LegIntent` — уже с предложенным размером ставки (после `StakingPort`),
  `BundleDecision` — вердикт гейта.
- Поэтому «`BetIntent` не содержит размера» относится к гипотезе стратегии;
  размер появляется между оценкой и гейтом, а не в исходном сигнале.
  `BetIntent` как класс в скелете отсутствует (приём сигналов — позже).

## Открытые вопросы

`Q-0014` — пороги допуска (вероятность разорения `P(ruin)`, просадка); `Q-0015` — экспозиция на
событие (сумма или взвешенная по корреляции); `Q-0058` — критерии
операционного live-допуска.
