---
id: SESSION-2026-12-25-13
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-validate, REQ-VALIDATE-001..007, ADR-0024, Q-0025, Q-0028, Q-0029, Q-0040, Q-0014, Q-0024]
---

# 2026-12-25 · 13 — спека `CAP-VALIDATE` и решения по CLV-контуру

**Цель сессии (вариант A):** спека `CAP-VALIDATE`: CLV-метрика (Shin основной +
proportional контроль + устойчивость знака), допуск gate M1, lookback и момент расчёта,
обработка выборки без Pinnacle; закрыть `Q-0028`/`Q-0029`/`Q-0025`, проверить `Q-0040`.
**Exit:** решения зафиксированы в `questions.md`/ADR; change `add-validate` с delta
`validate/spec.md`, `--strict` зелёный; у каждого требования сценарий и источник; gate и
exit criteria реализации — в `STATE.md`.

## Решили

- **`ADR-0024` — протокол `CAP-VALIDATE`.** Зафиксированы:
  - CLV = `odds_taken × p_fair − 1` против полного набора Pinnacle closing по
    `(fixture, market)`; Shin основной, proportional считается всегда, знак обязан
    совпадать; `MARKET_AVG` и частичный набор запрещены.
  - Статистика: страты рынок × лига, пул `reference_only`; кластерный bootstrap по
    событиям (по умолчанию 10 000 реплик, фиксированный `seed` в отчёте); Holm-поправка
    на число страт; порядок калибровка → CLV → ROI; провал калибровки — ранний стоп.
  - **`Q-0028` закрыт:** база lookback 72 ч, сетка 24/48/72/120 ч, для допуска 72 и
    консервативные 120 ч; край только на коротком lookback или разный знак 72 vs 120 →
    `LEAK_SUSPECTED`, допуск блокируется.
  - **`Q-0029` закрыт:** результат недоступен до `kickoff + settlement_offset` (база
    48 ч, сетка 24/48/72/120 ч, для допуска 48 и 120 ч); край только при раннем
    раскрытии или разный знак → `LEAK_SUSPECTED`.
  - **`Q-0025` закрыт:** ставка без эталона исключается только из CLV, остаётся в ROI;
    покрытие и доля исключённых — по сезону и рынку; 25/26 (46% Pinnacle) ограничен и не
    может быть единственным основанием допуска; смещение раскрывается, не подавляется.
  - **`Q-0040` закрыт:** `Europe/London` с DST; пустое `Time` — 23:59 местного дня без
    переноса даты; признак `kickoff_time_missing` и чувствительность без таких матчей.
  - Gate M1: только out-of-sample история счёта; CLV > 0 на 95%-м CI (Shin и
    proportional после Holm) и ROI ≥ 2% net на полной выборке; `PolicyCertificate` на
    тройку счёта, смена элемента/чужой счёт недействительны; отказ с числами и кодами;
    сайзинг/стресс с порогами из конституции (`Q-0014`); `producesEvidence=false` —
    «не доказательство» без сертификата.
  - Уточнение к `ADR-0012`: 46% — покрытие Pinnacle в 25/26 по `RES-01`, около 54% —
    доля исключённых (в `ADR-0012` 54% были названы покрытием).
- **Change `add-validate` создан и полон.** `proposal.md`; `specs/validate/spec.md` —
  7 требований `REQ-VALIDATE-001…007` (additive delta), у каждого ≥1 сценарий и
  `Источник:`; `design.md` и машиночитаемый `design/validate-report.schema.json`
  (`validate-report-v1`); `tasks.md` — 21 задача (0 выполнено; код не менялся).
- **Gate 1 `CAP-VALIDATE` пройден:** спека `L3-implementable`, блокирующих `Q` нет,
  сценарии и источники на месте, контракт отчёта машиночитаем; `--strict` зелёный.
  Gate M1 не пройден (live/реальные деньги только после доказанного края; `Q-0038`
  блокирует live/M1, `Q-0039` — Gate 1 `CAP-LEDGER`/`CAP-EXEC`).
- **Документы:** `questions.md` (Q-0025/28/29/40 закрыты, источники), `STATE.md`
  (фаза, зрелость, ключевые числа покрытия, ADR-0024, gate/exit criteria, открытые Q,
  следующая сессия), `02-glossary.md` (раздел «Валидация»: `CLV`,
  `prematch_lookback_hours`, `settlement_offset`, `LEAK_SUSPECTED`), `05-nfr.md`
  (NFR-07/08 и снятие строки ожидания Q-0028/29), `04-capability-map.md` (контур
  валидации и закрытые границы).

## Отложили

- Реализацию `CAP-VALIDATE` (21 задача `tasks.md`) — следующий срез; сейчас только
  требования, контракт и план.
- Хвост `add-accounts` (7 задач `CAP-CONTROL`: роли/`AccountMembership`, холодная
  конфигурация барьеров, журнал открытий, отчёт) — не выбран.
- Live-допуск и реальные деньги — после Gate M1; `Q-0014` (пороги конституции) и
  `Q-0024` (execution haircut) остаются открытыми параметрами/рисками.
- `Q-0038` (числа барьеров) и `Q-0039` (семантика Ledger) — блокируют live/M1 и
  Gate 1 `CAP-LEDGER`/`CAP-EXEC` соответственно.

## Следующий шаг

Сессия 14: реализация `add-validate` по `tasks.md` (контракт отчёта и временная база →
CLV → статистика/калибровка → чувствительность → покрытие/отчёт → gate M1 →
сайзинг/стресс → `mvn verify` и закрытие exit criteria из `STATE.md`).

## Проверки

`openspec validate add-validate --strict` — зелёный (7 ADDED требований, сценарии и
источники); `openspec validate --specs --strict` — `spec/feed` passed;
`openspec status --change add-validate --json` — `isPlanningComplete=true`, все 4
артефакта `done`; `design/validate-report.schema.json` разобран как JSON
(`ConvertFrom-Json`). Код не менялся, `mvn test`/`mvn verify` не перезапускались.
Ветка `main`.
