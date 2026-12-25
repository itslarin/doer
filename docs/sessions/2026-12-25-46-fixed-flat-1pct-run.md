---
id: SESSION-2026-12-25-46
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, ADR-0036, ADR-0033, ADR-0034, ADR-0035, REQ-STAKING-003, REQ-STRATEGY-008, REQ-STRATEGY-009, sessions/2026-12-25-45-fixed-flat-staking]
---

# 2026-12-25 · 46 — прогон fixed-flat 1% от первоначального банкролла

**Цель сессии:** выполнить полный архивный paper-прогон с
`fixed-flat-fraction` и `fraction_of_available=0.01` (ставка 1% от
первоначального размера счёта 300 000 = 3 000) и сохранить версию результатов
в `data/runs/`.
**Exit:** новая версия `data/runs/2026-12-25T19-29-53Z/` с 3 JSON-отчётами,
`strategy-config.json` и `run-manifest.json`; результаты/выводы зафиксированы;
`STATE.md`/`data/runs/README.md`/сессия/коммит обновлены.

## Решили

- **Прогон.** Команда `ArchiveRunCli --runs-dir data/runs` на `data/archive`
  (сезоны `1920…2526`), стратегия `baseline-elo-form`
  (`v-archive-2026-12-25`), `--staking-policy fixed-flat-fraction
  --staking-version archive-v1 --staking-param fraction_of_available=0.01`,
  банкролл 300 000, `lookback=72`, `offset=48`, `seed=0`, `replicates=1000`,
  `report-id=archive-full-fixed-flat-1pct`; системное время UTC
  `2026-12-25T19-29-53Z`; ~23 с.
- **Результаты версии `2026-12-25T19-29-53Z`.**
  - 27 972 матча загружено, 25 в карантине (как в прошлых прогонах);
  - ставка фиксированная **3 000** (1% × 300 000); ставок **5 741** (меньше,
    чем 21 876 у `flat-fraction 1.5%`: фиксированная ставка быстрее упирается
    в потолок/доступное при убытках), все рассчитаны;
  - turnover `17 223 000.00`, P&L `−1 633 650.0000` paper-единиц (ROI ≈ −9.5%);
  - `ValidationReport`: `REFUSED`, `CALIBRATION_FAILED` по всем 10 стратам
    X1X2; CLV Shin отрицательный во всех лигах (около −0.054…−0.088), ROI
    отрицательный; чувствительность lookback `LEAK_SUSPECTED`; `sizing`
    `prob_ruin=0`, `max_required_stake=3000`, `cvar≈−0.81`; stress ROI=0/ROI=−2%:
    `prob_ruin=0`, `cvar≈−0.81`.
  - Вывод: смена сайзинга на фиксированную ставку от первоначального банкролла
    не меняет знак края (модель по-прежнему без преимущества), лишь меняет
    масштаб/число ставок; Gate M1 отказывает.
- **Документы.** `data/runs/README.md` — добавлена версия; `STATE.md` —
  данные/следующая сессия; сессия 46; коммит.

## Отложили

- Gate M1 не пройден; live/реальные деньги — `ADR-0013`. `Q-0043`/`Q-0044`
  deferred. Выбор следующего среза/шага — сессия 47.

## Следующий шаг

Сессия 47: выбрать следующий срез/шаг и Gate 1/exit criteria в `STATE.md`
(`CAP-INTAKE`, итерация baseline/калибровки, `CAP-DETECT`); новые прогоны — с
`--runs-dir data/runs` и явной политикой/параметрами.

## Проверки

- `run-manifest.json`: `schema_version=archive-run-manifest-v2`,
  `staking_policy={name:fixed-flat-fraction, version:archive-v1,
  params:{fraction_of_available:0.01}}`, `generated_at=2026-12-25T19-29-53Z`.
- `openspec validate --specs --strict` — 10 passed, 0 failed; активных change нет.
- Код не менялся; `mvn verify` переиспользуется из сессии 45 (270 unit + 15 IT,
  0 failures/errors).
