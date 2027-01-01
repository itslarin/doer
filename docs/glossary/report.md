---
id: GLOSSARY-REPORT
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [ADR-0020, ADR-0028]
open_questions: [Q-0007]
---

# Глоссарий: `CAP-REPORT` (отчётность)

| Термин (идентификатор) | Русский термин | Определение | Примеры значений |
|---|---|---|---|
| `TrackRecord` | История результатов | Дополняемая только в конец (`append-only`) история отдельно по `Source` **и** по `Strategy`, в разрезе счёта и версии стратегии; исходы `WON`/`LOST`/`NOT_ACTIONABLE`/`UNRESOLVED`, решение стратегии `COMPOSED`/`REFUSED`/`NOT_APPLICABLE`; отказ от составления не портит статистику источника, смена версии не переписывает прошлую историю (`ADR-0028`) | `WON` + `COMPOSED`, оборот `100`, P&L `+115`; `REFUSED` с оборотом `0` и P&L `0` |

## Где реализовано/обеспечено

- `SourceId` и контракт `TrackRecordRecord`/`TrackRecordStore` введены
  (`shared/Model.kt`, `report/TrackRecordModels.kt`,
  `report/TrackRecordStore.kt`, `ADR-0028`).
- Записи атрибуции наполняет будущий `CAP-INTAKE` и стратегия.
- Отчёт счёта — `AccountReport`, `AccountMetricsCalculator`,
  `AutoResolutionSource`, `M1Criteria` (`report`).

## Открытые вопросы

`Q-0007` — доля автоматического разрешения (в отчёте без `CAP-INTAKE`
значение `null`, не `0`).
