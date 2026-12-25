# Design: add-lower-upper-fixed-flat-staking

## Контекст

`StakingContext` уже содержит `available` и `initialBankroll` (`ADR-0036`).
`FlatStakingPolicy` считает долю `available`, `FixedFlatStakingPolicy` — долю
`initialBankroll`. Нужны гибриды: Lower (фиксирует ставку от старта при росте
банка, масштабирует при падении) и Upper (масштабирует при росте, фиксирует при
падении).

## Решение

1. **Lower (`staking/LowerFixedFlatStakingPolicy.kt`).** Дескриптор
   `lower-fixed-flat-fraction`, параметр `fraction_of_available` ∈ (0,1],
   версия. `base = min(available, initialBankroll)`; если `available` не
   положителен — `Money.ZERO`; иначе `stake = floor_2(base × fraction)`.
2. **Upper (`staking/UpperFixedFlatStakingPolicy.kt`).** Дескриптор
   `upper-fixed-flat-fraction`; `base = max(available, initialBankroll)`;
   `stake = floor_2(base × fraction)`. При «банк» используется
   `StakingContext.available` (свободные средства счёта), как в `flat-fraction`;
   лимиты/достаточность проверяет risk-гейт.
3. **Контракт (`staking/StakingModels.kt`).** Константы имён, оба имени в
   `FRACTION_POLICIES` (валидация ровно `fraction_of_available` ∈ (0,1]),
   методы `lowerFixedFlatFraction()`/`upperFixedFlatFraction()`, ветки
   `DefaultStakingPolicyFactory`. Схема обновлена:
   `design/staking-policy-config.schema.json` (enum имён).
4. **CLI/манифест.** Изменений не требуется: `--staking-policy
   lower-fixed-flat-fraction` / `upper-fixed-flat-fraction` +
   `--staking-param fraction_of_available=...` идут через ту же фабрику;
   `archive-run-manifest-v2` фиксирует имя/версию/параметры.

## Тесты

- `LowerUpperFixedFlatStakingPolicyTest`: Lower (500k→3000, 100k→1000, 0→0,
  округление вниз), Upper (500k→5000, 100k→3000, 0→доля старта), проверки
  доли/версии.
- `StakingPolicyConfigTest`: контракт/JSON/фабрика для обоих имён, отказ
  невалидных параметров.

## Риски / границы

- «Банк» = `available`; при активных резервах граница X применяется к
  `available`, а не к полному bankroll — согласовано с `flat-fraction`.
- Округление вниз до 2 знаков.
- Gate M1, AL-1 paper, `ADR-0013`, существующие политики не меняются.

## Migration Plan

1. `ADR-0037`; change `add-lower-upper-fixed-flat-staking` (`proposal`, дельта
   `REQ-STAKING-004`, design + schema, tasks).
2. Код/тесты; `mvn verify`, `openspec validate --specs --strict`; синхронизация
   `staking`, обновление docs/сессии 47, архивация change, коммит.

Откат: удалить два класса/ветки фабрики и имена из `FRACTION_POLICIES`; прочие
политики не затрагиваются.
