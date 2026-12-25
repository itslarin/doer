---
id: SESSION-2026-12-26-48
status: reviewed
maturity: L3-implementable
updated: 2026-12-26
sources: [STATE, ADR-0037, ADR-0033, ADR-0034, ADR-0035, ADR-0036, REQ-STAKING-004, REQ-STRATEGY-008, REQ-STRATEGY-009, sessions/2026-12-25-47-lower-upper-fixed-flat, sessions/2026-12-25-46-fixed-flat-1pct-run]
---

# 2026-12-26 · 48 — прогон lower-fixed-flat 1% от стартового размера

**Цель сессии:** выполнить полный архивный paper-прогон с
`lower-fixed-flat-fraction` и `fraction_of_available=0.01` и сохранить версию
результатов в `data/runs/`.
**Exit:** новая версия `data/runs/2026-12-25T22-54-35Z/` с 3 JSON-отчётами,
`strategy-config.json` и `run-manifest.json`; результаты/выводы зафиксированы;
`STATE.md`/`data/runs/README.md`/сессия/коммит обновлены.

## Решили

- **Прогон.** `ArchiveRunCli --runs-dir data/runs` на `data/archive`
  (сезоны `1920…2526`), стратегия `baseline-elo-form`
  (`v-archive-2026-12-25`), `--staking-policy lower-fixed-flat-fraction
  --staking-version archive-v1 --staking-param fraction_of_available=0.01`,
  банкролл 300 000, `lookback=72`, `offset=48`, `seed=0`, `replicates=1000`,
  `report-id=archive-full-lower-fixed-flat-1pct`; системное время UTC
  `2026-12-25T22-54-35Z`; ~163 с.
- **Результаты версии `2026-12-25T22-54-35Z`.**
  - 27 972 матча загружено, 25 в карантине;
  - ставок **21 876** — как у `flat-fraction 1.5%` и заметно больше, чем 5 741
    у `fixed-flat-fraction 1%`: при падении банка ниже стартового ставка
    уменьшается (1% от текущего `available`), не упираясь в потолок/остаток и
    не отключаясь досрочно; при росте банка выше стартового ставка
    фиксирована на 3 000;
  - turnover `16 909 984.64`, P&L `−1 865 788.3674` paper-единиц (ROI ≈ −11.0%);
  - `ValidationReport`: `REFUSED`, `CALIBRATION_FAILED` по всем 10 стратам
    X1X2; CLV Shin и ROI отрицательные во всех лигах (набор ставок совпадает с
    flat 1.5%: те же сигналы, меняется только размер);
  - `sizing`: `prob_ruin=1.0`, `max_required_stake=3000`, `cvar≈−1.0`;
    stress ROI=0: `prob_ruin=0`, ROI=−2%: `prob_ruin=0.019`, `cvar≈−1.0`.
  - Вывод: lower-политика действительно даёт больше ставок, чем fixed-flat 1%
    (21 876 против 5 741), но знак края не меняет — модель по-прежнему без
    преимущества; Gate M1 отказывает.
- **Документы.** `data/runs/README.md` — добавлена версия; `STATE.md` —
  данные/следующая сессия; сессия 48; коммит.

## Отложили

- Gate M1 не пройден; live/реальные деньги — `ADR-0013`. `Q-0043`/`Q-0044`
  deferred. Выбор следующего среза/шага — сессия 49; при желании — прогон
  `upper-fixed-flat-fraction`.

## Следующий шаг

Сессия 49: выбрать следующий срез/шаг и Gate 1/exit criteria в `STATE.md`.

## Проверки

- `run-manifest.json`: `schema_version=archive-run-manifest-v2`,
  `staking_policy={name:lower-fixed-flat-fraction, version:archive-v1,
  params:{fraction_of_available:0.01}}`,
  `generated_at=2026-12-25T22-54-35Z`.
- `openspec validate --specs --strict` — 10 passed, 0 failed; активных change нет.
- Код не менялся; `mvn verify` переиспользуется из сессии 47 (274 unit + 15 IT,
  0 failures/errors).
