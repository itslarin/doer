---
id: SESSION-2026-12-25-45
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, ADR-0036, ADR-0035, ADR-0027, ADR-0017, REQ-STAKING-001, REQ-STAKING-002, REQ-STAKING-003, REQ-STRATEGY-010, sessions/2026-12-25-25-staking-policy-config-versions, sessions/2026-12-25-44-staking-policy-cli]
---

# 2026-12-25 · 45 — FixedFlatStakingPolicy (доля первоначального размера счёта)

**Цель сессии:** добавить `FixedFlatStakingPolicy` (`fixed-flat-fraction`),
которая для счёта с первоначальным размером X всегда ставит
`fraction_of_available × X`, а не долю текущего `available`.
**Exit:** `initialBankroll` в `StakingContext`; политика, контракт и фабрика
поддерживают `fixed-flat-fraction`; CLI выбирает её по имени; тесты/ADR-0036/
STATE/сессия/коммит обновлены; `mvn verify` и `openspec validate --specs
--strict` зелёные.

## Решили

- **`StakingContext.initialBankroll: Money`.** Контекст политики дополнен
  первоначальным размером **своего** счёта (genesis/opening bankroll,
  положительный). `ReplayRunner` передаёт `openingBankroll =
  ledger.bankroll(accountId)` на старте replay (до ставок); `SizingStress` —
  стартовый `bankroll` симуляции. Другие счета не видны.
- **`FixedFlatStakingPolicy`.** Новый файл `staking/FixedFlatStakingPolicy.kt`:
  дескриптор `fixed-flat-fraction`, версия из конфигурации, параметр
  `fraction_of_available` ∈ (0,1] без дефолта. `size = floor_2(fraction ×
  initialBankroll)`; не зависит от `available`, `losingStreak`, `drawdown`.
  Risk-гейт (`MinimalRiskGate`) по-прежнему проверяет потолок/достаточность
  available и отклоняет непроходящую ставку.
- **Контракт и фабрика.** `AccountStakingPolicyConfig` валидирует
  `fraction_of_available` одинаково для `flat-fraction` и
  `fixed-flat-fraction`; `fixedFlatFraction()`; `DefaultStakingPolicyFactory`
  создаёт `FixedFlatStakingPolicy` по имени. JSON-формат и CLI-флаги
  `--staking-policy`/`--staking-param` не менялись; манифест v2 пишет
  `staking_policy{name,version,params}`.
- **Тесты.** `FixedFlatStakingPolicyTest` (ставка 4500 при initial=300000 и
  меняющемся available/просадке; база — initialBankroll, не available; диапазон
  параметра), `StakingPolicyConfigTest` (контракт/фабрика/JSON для
  fixed-flat-fraction), `ReplayRunnerTest` (все три ставки 4500.00 после
  выигрыша/убытка — initialBankroll дошёл до контекста),
  `ArchiveRunCliTest` (CLI выбирает `fixed-flat-fraction` по имени, манифест v2
  и summary содержат имя/версию/параметр). Обновлены все конструкторы
  `StakingContext` (registry/config/sizing/replay). Итого `mvn verify` — 270
  unit + 15 IT, 0 failures/errors.
- **Документы.** `ADR-0036`; change `add-fixed-flat-staking` архивирован;
  `REQ-STAKING-001` (контекст с `initialBankroll`) и `REQ-STAKING-003` в
  основной `staking`; `data/runs/README.md` (`flat-fraction` и
  `fixed-flat-fraction`), глоссарий, `STATE.md`/`04-capability-map.md`/сессия/
  коммит обновлены.

## Отложили

- Другие политики (мартингейл и т.п.) не вводились; архитектура позволяет
  добавить ветку в `DefaultStakingPolicyFactory` и вызывать по имени.
- Gate M1 не пройден (полный прогон `REFUSED`); live/реальные деньги —
  `ADR-0013`; `Q-0043`/`Q-0044` deferred. Выбор следующего среза — сессия 46.

## Следующий шаг

Сессия 46: выбрать следующий срез/шаг и Gate 1/exit criteria в `STATE.md`
(`CAP-INTAKE` после снятия `Q-0007`/`Q-0019`/`Q-0004`, итерация
baseline/калибровки, `CAP-DETECT`); для фиксированной ставки запускать с
`--staking-policy fixed-flat-fraction --staking-param fraction_of_available=<доля>`.

## Проверки

- `openspec validate add-fixed-flat-staking --strict` — valid (до архивации);
  `openspec validate --specs --strict` — 10 passed, 0 failed; активных change нет.
- `design/staking-policy-config.schema.json` разобран как JSON.
- `mvn verify` — 270 unit + 15 IT, 0 failures/errors.
- `ArchiveRunCliTest`: `fixed-flat-fraction` в `--runs-dir` → summary/manifest
  содержат `fixed-flat-fraction`, версию и `fraction_of_available=0.02`.
