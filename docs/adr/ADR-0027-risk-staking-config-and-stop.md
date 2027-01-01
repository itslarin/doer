---
id: ADR-0027
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [Q-0014, Q-0041, Q-0007, Q-0015, Q-0019, Q-0004, ADR-0001, ADR-0004, ADR-0007, ADR-0013, ADR-0017, ADR-0020, ADR-0025, REQ-RISK-001..003, REQ-STAKING-001..002, REQ-CONTROL-001..002, sessions/2026-12-25-22-choose-risk-staking-slice, sessions/2026-12-25-23-add-risk-staking]
open_questions: [Q-0014, Q-0041]
---
# ADR-0027: Контракты CAP-RISK/CAP-STAKING, версии конфигурации и стоп/старт счёта

## Контекст
Срез `CAP-RISK`/`CAP-STAKING` + `CAP-CONTROL` (выбран в сессии 22) должен заменить
заглушки `MinimalRiskGate`/`FlatStakingPolicy` на per-account конституцию и политику,
сделать `PolicyCertificate` активным ограничением, ввести независимые версии
конфигурации счёта и стоп/старт с асимметрией `ADR-0004`. Спеки `risk`, `staking`,
`control` были L2: требования есть, но контракты (поля конституции, вход гейта,
хранение версий, поведение без значений, семантика стопа/старта) не зафиксированы
машиночитаемо. Открытые `Q-0015` (`Exposure.net = gross` до решения), `Q-0014`
(числовые пороги), `Q-0011` (определение холодного состояния) не блокируют срез:
они либо параметры, либо границы cold-операции. Числовая длительность задержки
ослабления/старта не задана ни одним артефактом — новый `Q-0041` (deferred).

## Решение

1. **Канонические типы сертификата.** `PolicyTriple` и `PolicyCertificate` переносятся
   в модуль `risk` (из `validate.domain`); `validate` импортирует их из `risk`, обратной
   зависимости нет. `PolicyCertificate.isValidFor(triple)` сохраняет семантику
   `ADR-0020`; смена любого элемента тройки или банкролла делает сертификат
   недействительным. Персистентность сертификата вне среза (paper).
2. **`RiskConstitution` — типизированный контракт (`design/risk-constitution.schema.json`).**
   Неизменяемое значение на счёт: `account_id`, `version`, `limits`:
   - `max_stake_fraction_of_available` ∈ (0,1] — потолок суммы ставок bundle от
     `available` счёта (`STAKE_CAP`);
   - `max_event_exposure_fraction` ∈ [0,1] — потолок `Exposure.gross` по событию от
     `bankroll` счёта (`EVENT_EXPOSURE`; `net = gross` до `Q-0015`);
   - `max_drawdown_fraction` ∈ [0,1] — при `portfolio.drawdown ≥ порога` отказ
     `DRAWDOWN_CAP`;
   - `max_concurrent_orders` ≥ 1 — число незавершённых ордеров счёта
     (`CONCURRENT_ORDERS`);
   - `allowed_venues` — непустое множество `VenueId` (`VENUE_NOT_ALLOWED`);
   - `allowed_markets` — непустое множество `Market` (`MARKET_NOT_ALLOWED`).
   Все поля обязательны при наличии конституции; значения — параметры холодной
   конфигурации (`Q-0014`), в коде/спеке не зашиваются. Нет активной/валидной
   конституции — отказ `CONSTITUTION_INCOMPLETE` (fail closed, без значений по
   умолчанию). Семантических запретов нет (`ADR-0009`).
3. **Контракт risk-гейта.** `RiskPort.decide(intent: BundleIntent, context: RiskContext)`,
   где `RiskContext` строится только из проекций счёта в той же транзакции под локом
   якоря: `available: Money` (единый пул, `ADR-0025`), `portfolio: PortfolioSnapshot`,
   `exposureByFixture: Map<FixtureId, Exposure>`, `openOrders: Int`. Структурные
   проверки всегда: ненулевая положительная ставка, `minOdds > 1.0`, известная
   площадка из `available`, достаточность `available` (`INSUFFICIENT_AVAILABLE`).
   Лимиты конституции — поверх них; отказ не пишет событий и не меняет проекции;
   единый гейт для автономного и ручного режима (`ADR-0001`). `LedgerTransaction`
   получает `openOrders(): List<OpenOrder>` (orderId, venueId, remainingReserved,
   matched) — это же используется стопом счёта.
4. **`StakingPolicy` — per-account плагин (`design/staking-policy-config.schema.json`).**
   Активная привязка счёта: дескриптор `(name, version)` + параметры политики;
   версия дескриптора входит в тройку сертификата. `StakingPolicyRegistry` разрешает
   политику по `accountId`; `StakingContext` — только `available`, `losingStreak`,
   `drawdown` своего счёта. Нет активной политики — размер не предлагается
   (`POLICY_NOT_CONFIGURED`), тихого значения по умолчанию нет. `FlatStakingPolicy` —
   плагин с явным параметром `fraction_of_available` без дефолта в коде; смена
   параметра/версии — новая версия политики счёта.
5. **Версии конфигурации счёта.** Append-only история по `(account_id, kind)` для
   `STRATEGY`, `STAKING_POLICY`, `RISK_CONSTITUTION`, `DETECTOR`; версия уникальна в
   пределах `(account_id, kind)`, активная версия на момент `at` — последняя
   не отменённая с `effective_at ≤ at`. Изменение создаёт версию только своего
   счёта; прежние версии остаются для аудита. Классификация изменений:
   - `RISK_CONSTITUTION`: сравнение числовых лимитов/множеств; чистое ужесточение —
     мгновенно (`effective_at = now`); чистое ослабление — отложено; смешанное
     изменение отклоняется `MIXED_CONFIG_CHANGE` (разбить на два);
   - `STRATEGY`/`STAKING_POLICY`/`DETECTOR`: количественного порядка нет — любое
     изменение считается потенциальным ослаблением и получает задержку.
   Ослабление получает `effective_at = now + control_change_delay`; ужесточение или
   стоп мгновенно отменяют все ожидающие ослабления/старт счёта. Значение
   `control_change_delay` — параметр холодной конфигурации (`Q-0041`, deferred);
   без значения отложенное ослабление/старт отклоняются (fail closed), значение по
   умолчанию не подставляется. Холодный характер операции — граница вызова
   (детектор холодного состояния ждёт `Q-0011`).
6. **Стоп/старт счёта.** `AccountStatus = ACTIVE | STOPPED`; стоп доступен роли
   `OWNER`/`WORK` (`AccountOperation.STOP_START`) и применяется мгновенно в одной
   транзакции под локом якоря: статус `STOPPED` + `OrderCancelled` по каждому
   незавершённому ордеру (fold освобождает остаток резерва; matched-позиции доживают
   до расчёта). Внешний `VenuePort.cancel` вызывается после коммита; отказ площадки
   не откатывает ledger-статус. `OrderReservationService` под тем же локом отклоняет
   резервирование остановленного счёта кодом `ACCOUNT_STOPPED`. Старт — холодная
   операция с задержкой `control_change_delay` (ожидающий старт; `effective_at`),
   другие счета не затрагиваются. Факт останова пишется в `account_stop` как и раньше
   (ссылка в журнале открытий).
7. **Активное ограничение `PolicyCertificate`.** `CertificateAdmission` — чистая
   проверка `(certificate, current: PolicyTriple) -> Admitted | CERTIFICATE_MISSING |
   CERTIFICATE_STALE`; сертификат чужого счёта/прежней тройки не допускается.
   В AL-1 paper допуск не требуется (`ADR-0007`): отсутствие сертификата не блокирует,
   но предъявленный недействительный сертификат не принимается как основание допуска.
   Live-путь (физически отсутствует в сборке, `ADR-0013`) обязан требовать
   `Admitted` по текущей тройке; контракт проверяется доменными тестами. Любое
   изменение конфигурации или банкролла аннулирует сертификат.

## Компромиссы
- Канонические типы сертификата переезжают в `risk`, `validate` начинает зависеть от
  `risk` (уже зависит через `RiskPort`); зато нет цикла `risk → validate`.
- Конституция обязательна целиком: бумажный счёт без cold-конституции не ставит
  (отказ `CONSTITUTION_INCOMPLETE`), зато fail closed и никаких чисел-констант в коде;
  значения `Q-0014` задаются конфигурацией.
- Смешанное изменение конституции отклоняется, а не раскладывается автоматически:
  проще аудит и нет риска задержать ужесточение; цена — две операции вместо одной.
- Изменения стратегии/политики/детектора всегда отложены: консервативно, хотя
  «ужесточение» политики недоказуемо численно.
- Стоп освобождает резерв в ledger до ответа площадки: при отказе внешнего `cancel`
  ledger уже консервативно освободил резерв (позиции не тронуты), расхождение
  сверяется отдельно; live-адаптеров в сборке нет (`ADR-0013`).
- `Q-0014` (пороги) и `Q-0041` (длительность задержки) остаются deferred-параметрами;
  Gate 1 они не блокируют, live без значений fail-closed.

## Где реализовано/обеспечено
- Требования: `openspec/specs/risk/spec.md` (`REQ-RISK-001…003`),
  `openspec/specs/staking/spec.md` (`REQ-STAKING-001…002`),
  `openspec/specs/control/spec.md` (`REQ-CONTROL-001…002`); change
  `openspec/changes/archive/2026-12-25-add-risk-staking/` (14/14 задач).
- Контракты: `openspec/changes/archive/2026-12-25-add-risk-staking/design.md`,
  `design/risk-constitution.schema.json`, `design/staking-policy-config.schema.json`;
  существующие точки — `src/main/kotlin/com/example/doer/risk/RiskPort.kt`,
  `src/main/kotlin/com/example/doer/staking/StakingPort.kt`,
  `src/main/kotlin/com/example/doer/ledger/LedgerPort.kt`,
  `src/main/kotlin/com/example/doer/control/ControlModels.kt`.
- Реализация кода/схемы — по `tasks.md` change `add-risk-staking`. Частично
  реализовано (сессия 24): `risk/PolicyContract.kt` (`PolicyTriple`,
  `PolicyCertificate`, `Stratum`, `CertificateAdmission`),
  `risk/RiskModels.kt` (`RiskConstitution`, `RiskContext`),
  `risk/RiskConstitutionStore.kt`, `risk/AccountRiskGate.kt`,
  `risk/adapter/outbound/json/RiskConstitutionJson.kt`,
  `risk/adapter/outbound/jdbc/JdbcRiskConstitutionStore.kt`,
  `src/main/resources/db/changelog/risk/2026-12-26-risk-constitution.sql`,
  `ledger/LedgerPort.kt` (`OpenOrder`, `openOrders`), `LedgerFold`; тесты
  `AccountRiskGateTest`, `RiskConstitutionContractTest`, `RiskConstitutionStoreIT`,
  `LedgerFoldTest`. Реализовано (сессия 25): `staking/StakingModels.kt`
  (`AccountStakingPolicyConfig`, `StakingPolicyRegistry`/`Factory`, `StoreBackedStakingPolicyRegistry`),
  `staking/StakingPolicyConfigJson.kt`, `StakingPolicyConfigStore`/`JdbcStakingPolicyConfigStore`,
  миграция `db/changelog/staking/2026-12-26-staking-policy.sql`,
  `FlatStakingPolicy` с обязательным `fractionOfAvailable`; `ReplayRunner`/`RunValidation`/
  `SizingStress` разрешают политику по `accountId`; `control/AccountConfigModels.kt`
  (`ConfigKind`, `AccountConfigVersion`, `AccountConfigStore`), `JdbcAccountConfigStore`,
  `ConfigChangeClassifier`, `ControlService.configureAccount` (`control_change_delay`
  в `ControlProperties`), миграция `db/changelog/control/2026-12-26-config-stop.sql`;
  тесты `StakingPolicyConfigTest`, `StakingPolicyRegistryTest`,
  `StakingPolicyConfigStoreIT`, `ControlConfigServiceTest`, `AccountConfigStoreIT`.
  Реализовано (сессия 26): `shared/AccountStatus.kt` (`AccountStatus`,
  `AccountStatusReader`), `AccountStatusRecord`/`account_status` (миграция
  `control/2026-12-26-config-stop.sql`), `ControlService.stopAccount`/`startAccount`
  (стоп под локом якоря: `OrderCancelled` по `OpenOrder` + `account_stop` +
  отмена ожидающих версий; `VenuePort.cancel` после коммита; старт отложен),
  `OrderReservationService` (`ACCOUNT_STOPPED`), `risk/AccountAdmissionService`
  (текущая тройка из активных версий и ledger, `CertificateAdmission`),
  синхронизация `configureAccount` с `RiskConstitutionStore`/`StakingPolicyConfigStore`
  (и `cancelPending` в них); тесты `ControlStopStartTest`, `AccountAdmissionServiceTest`,
  `ControlConfigServiceTest`, `ControlServiceIT`, `OrderReservationServiceTest`.
  Остаётся: синхронизация основных спек и архивация change (задача 6.2);
  заглушка `MinimalRiskGate` ещё в коде (удаление/перевод production-путей — при
  закрытии среза/следующем срезе).
- Сессии: `docs/sessions/2026-12-25-22-choose-risk-staking-slice.md`,
  `docs/sessions/2026-12-25-23-add-risk-staking.md`.
