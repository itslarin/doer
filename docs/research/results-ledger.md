---
id: RES-LEDGER
status: reviewed
maturity: L2-specified
updated: 2027-01-01
sources: [RES-01, ADR-0040, ADR-0041, ADR-0042, ADR-0043, ADR-0044, ADR-0045, ADR-0046, ADR-0047, ADR-0048, ADR-0049]
open_questions: []
---

# Реестр результатов исследования

Сводка проверок и прогонов. Исследование идёт параллельно live-контуру
(`ADR-0049`) и **не является условием live**; ни один результат ниже не выдаёт
`PolicyCertificate` и не является доказательством Gate M1. Детали экономики
архива и покрытия — в `venue-economics.md` (`RES-01`).

## Итог

| Направление | Прогон / проверка | Результат | Вывод |
|---|---|---|---|
| Футбол, `baseline-elo-form` | полный архив 70 CSV, `data/runs/` | 27 972 матча загружено, 25 в карантине, 21 876 ставок, turnover 17 778 715.86, P&L −1 960 647.51; `REFUSED` (`CALIBRATION_FAILED`, CLV/ROI отрицательные) | края нет; стратегия — baseline для проверки инфраструктуры |
| Футбол, `totals-poisson-ou25` | `data/runs/2026-12-26T17-55-45Z/` | 17 528 ставок, ROI −7.72%; `REFUSED` (`CLV_NOT_SIGNIFICANT`/`COVERAGE_INSUFFICIENT`: не было Pinnacle closing `OU_2_5`) | отрицательный |
| Футбол, `totals-poisson-ou25` + Pinnacle `OU_2_5` | `data/runs/2026-12-27T00-06-49Z/` | 27 966 загружено, 31 в карантине, 17 532 ставки, turnover 23 046 670.90, P&L −1 771 795.1095 (ROI −7.69%); `REFUSED` (`CALIBRATION_FAILED` по всем 10 лигам; CLV 20 записей отрицательны) | отрицательный |
| Движение линии (кандидат `away`, `open→T−1ч ≥ 0.03`, `h1 ∈ 1.30–1.40`) | `data/archive-movement/rest/` (28 турниров, 40 001 матч) | n = 1 200 / 512 матчей, ROI −7.86%, 95% CI [−13.98, −1.74], CLV −0.64%, entry > close 35.7%; база без падения: n = 2 148, ROI −5.97% | `REJECT_CANDIDATE`; в стратегию/бэктест не переносится |
| Баскетбол `MVP-0b`, стратегия-заглушка | `data/basketball/runs/2026-12-27T03-44-37Z/` | 919 ставок, ROI −6.05%, CLV отрицательный, 2 ставки вне CLV; `gate_m1_evidence=false`, `certificate=null` | отрицательный, исследовательский |
| Баскетбол `MVP-0b`, `basketball-totals-pace-ou` | `data/basketball/runs/2026-12-27T04-09-27Z/` | 626 ставок, ROI −9.23%, CLV Shin −0.0553 / proportional −0.0554 (n = 623, 3 вне CLV); `gate_m1_evidence=false`, `certificate=null` | отрицательный, исследовательский |

## Что это значит

- **Найденного края нет.** Все проверенные стратегии и кандидаты дали
  отрицательный ROI/CLV; baseline-прогоны использовались для проверки
  инфраструктуры, а не как доказательство прибыльности.
- **Порог экономики.** Средняя маржа рынка при закрытии 5.51%, Pinnacle 3.13%;
  наивная ставка «всегда на хозяев» по средней цене даёт ROI −6.40%
  (`RES-01`). Архивные цены — не цены доступных площадок; execution haircut
  не измерен (`Q-0024`).
- **Слой гипотез.** Машинный протокол `hypothesis-protocol-v1`, OOS-разбиение,
  Holm-поправка и append-only реестр `data/hypotheses/` реализованы в
  `CAP-VALIDATE` (`ADR-0040`, `ADR-0042`, `ADR-0044`); решения
  `CONTINUE_RESEARCH`/`REJECT_CANDIDATE`/`INSUFFICIENT_DATA`. Для
  exploratory-гипотез разрешено повторное использование
  `data/archive-movement/` при обязательной пре-регистрации (`ADR-0043`);
  `RES-02` перенесён в реестр как исторический backfill (`Q-0047`).
- **Границы.** Результаты не меняют `ADR-0010`/`ADR-0024`, не выдают
  `PolicyCertificate` и не блокируют live-контур (`ADR-0049`).
