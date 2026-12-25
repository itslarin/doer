# Design: add-fixed-flat-staking

## Контекст

`FlatStakingPolicy` (`flat-fraction`, `ADR-0027`) — доля текущего `available`.
Нужна `FixedFlatStakingPolicy`: для счёта с первоначальным размером X ставка
всегда `fraction_of_available × X`. `StakingContext` содержал только
`accountId`, `available`, `losingStreak`, `drawdown`; `ReplayRunner` и
`SizingStress` знают стартовый банкролл, но не передавали его политике.

## Решение

1. **`StakingContext` (`staking/StakingPort.kt`).** Добавлено
   `initialBankroll: Money` (положительный) — первоначальный размер своего
   счёта. `ReplayRunner`: `openingBankroll = ledger.bankroll(accountId)` в
   начале `replay` (до любых ставок) передаётся в `decide(...)` и в контекст;
   `SizingStress`: `initialBankroll = Money(bankroll)` (стартовый банкролл
   симуляции). Другие счета и общий банкролл не используются.
2. **`FixedFlatStakingPolicy` (`staking/FixedFlatStakingPolicy.kt`).**
   Конструктор `(fractionOfAvailable, version)`; проверки `(0,1]` и непустой
   версии; дескриптор `StakingDescriptor("fixed-flat-fraction", version)`.
   `size` = `initialBankroll.units × fraction`, `setScale(2, DOWN)`,
   `Money.ZERO` если `initialBankroll` не положителен. Ни `available`, ни
   `losingStreak`, ни `drawdown` не влияют на размер.
3. **Контракт (`staking/StakingModels.kt`).**
   `AccountStakingPolicyConfig.FIXED_FLAT_FRACTION_POLICY = "fixed-flat-fraction"`;
   для обоих fraction-политик требуется ровно `fraction_of_available` ∈ (0,1];
   `fixedFlatFraction()` возвращает параметр; `DefaultStakingPolicyFactory`
   создаёт `FixedFlatStakingPolicy` по имени. Схема контракта обновлена:
   `design/staking-policy-config.schema.json`. JSON-формат не меняется, поэтому
   `StakingPolicyConfigJson` и CLI (`--staking-policy fixed-flat-fraction
   --staking-param fraction_of_available=...`) работают без изменений;
   манифест v2 уже пишет `staking_policy{name,version,params}`.
4. **Risk-гейт.** Политика по-прежнему только предлагает размер;
   `MinimalRiskGate` проверяет положительность, потолок (5% текущего
   `available` по умолчанию) и достаточность `available`; при отказе ордер не
   создаётся (сценарий в `REQ-STAKING-003`).

## Risks / Trade-offs

- Расширение `StakingContext` — контрактное изменение; обновлены все
  конструкторы (replay, sizing, тесты).
- Фиксированная ставка от X может превышать available после глубоких убытков —
  это не скрывается: risk-гейт отклоняет ставку.
- Имя параметра `fraction_of_available` едино для обоих fraction-политик; для
  `fixed-flat-fraction` его база — `initialBankroll` (явно в спеке/ADR).

## Migration Plan

1. `ADR-0036`; change `add-fixed-flat-staking` (proposal, `MODIFIED
   REQ-STAKING-001`, `ADDED REQ-STAKING-003`, design + schema, tasks).
2. Код/тесты; `mvn verify`, `openspec validate --specs --strict`; синхронизация
   основной `staking`; обновление `STATE.md`/`04-capability-map.md`/глоссария/
   README/сессии 45; архивация change; коммит.

Откат: убрать `FixedFlatStakingPolicy`/ветку фабрики и `initialBankroll` из
`StakingContext`; `flat-fraction` остаётся совместимым.
