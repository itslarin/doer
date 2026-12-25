# Design: add-risk-staking

## Контекст

См. `proposal.md` и `docs/adr/ADR-0027-risk-staking-config-and-stop.md`. Срез
закрывает `REQ-RISK-001…003`, `REQ-STAKING-001…002`, `REQ-CONTROL-001…002` и заменяет
заглушки `MinimalRiskGate`/`FlatStakingPolicy` на per-account конфигурацию.
`PolicyTriple`/`PolicyCertificate` уже существуют в `validate.domain` (`REQ-VALIDATE-003`),
но `risk` не может на них ссылаться без цикла модулей; перенос в `risk` — часть среза.

## Goals / Non-Goals

**Goals:**
- `L3-implementable` контракты для конституции, risk-гейта, политики сайзинга,
  версий конфигурации, стопа/старта и активной проверки сертификата.
- Машиночитаемые контракты: `design/risk-constitution.schema.json`,
  `design/staking-policy-config.schema.json`; типы Kotlin и миграции — в задачах.
- Зафиксировать deferred-параметры без чисел: `Q-0014` (значения лимитов),
  `Q-0041` (`control_change_delay`), fail closed при отсутствии.

**Non-Goals:**
- Числовые значения `Q-0014`/`Q-0041` не выбираются и в код не зашиваются.
- Live-адаптеры и допуск live (`ADR-0013`); `PolicyCertificate` в live проверяется
  контрактом, но live-пути в сборке нет.
- `Q-0015` (корреляция; `Exposure.net = gross`), `Q-0020`, `Q-0021` (вне среза).
- Полные отчёты `CAP-REPORT`; изменения `feed`/`strategy` поведения, кроме вызовов
  новых контрактов.

## Decisions

### 1. Канонические типы и модули
- `PolicyTriple`, `PolicyCertificate` (и вложенный `Stratum`) переносятся в
  `com.example.doer.risk` (`PolicyContract.kt`); `validate` импортирует их. `PolicyCertificate.isValidFor`
  не меняет семантику. `CertificateAdmission` (чистая функция) возвращает
  `Admitted | CertificateMissing | CertificateStale`; коды — часть типизированного
  результата. В paper (`AL-1`, `ADR-0007`) сертификат не требуется, но
  предъявленный невалидный не принимается; live-контракт требует `Admitted`.
- `RiskPort.decide(intent, context: RiskContext)` заменяет `(intent, available: Map)`.
  `RiskContext` — только проекции счёта:
  ```kotlin
  data class RiskContext(
      val accountId: AccountId,
      val available: Money,                 // единый пул счёта (ADR-0025)
      val portfolio: PortfolioSnapshot,     // bankroll, peak, drawdown, losingStreak
      val exposureByFixture: Map<FixtureId, Exposure>,
      val openOrders: Int,
  )
  ```
  Контекст строит `OrderReservationService` внутри `LedgerPort.inAccountTransaction`
  под локом якоря; `validate.SizingStress` строит эквивалентный контекст на
  симуляции. `RiskPort.constitutionVersion(accountId)` остаётся.
- `LedgerTransaction.openOrders(): List<OpenOrder>` и `LedgerState.openOrders()`
  (`OpenOrder(orderId, venueId, remainingReserved, matched)`) — из `LedgerFold`;
  используется risk-гейтом (`CONCURRENT_ORDERS`) и стопом (отмена незавершённых).

### 2. `RiskConstitution` и `AccountRiskGate`
- Контракт — `design/risk-constitution.schema.json`; JSON-кодек
  `com.example.doer.risk.RiskConstitutionJson`; Kotlin:
  ```kotlin
  data class RiskConstitution(
      val accountId: AccountId,
      val version: String,
      val maxStakeFractionOfAvailable: BigDecimal,
      val maxEventExposureFraction: BigDecimal,
      val maxDrawdownFraction: BigDecimal,
      val maxConcurrentOrders: Int,
      val allowedVenues: Set<VenueId>,
      val allowedMarkets: Set<Market>,
  )
  ```
  Валидация значений в конструкторе/кодеке; `CONSTITUTION_INCOMPLETE` — если активной
  конституции нет. Поля не null: «не задано» = конституции нет, а не частичный набор.
- `AccountRiskGate : RiskPort`: резолвит активную конституцию счёта на момент `at`
  (`RiskConstitutionStore.activeAt(accountId, at)`), проверяет в порядке:
  1) конституция есть/валидна → иначе `CONSTITUTION_INCOMPLETE`;
  2) положительная ставка (`STAKE_CAP`), `minOdds > 1.0` (`MIN_ODDS_UNMET`);
  3) `allowedVenues` (`VENUE_NOT_ALLOWED`), `allowedMarkets` (`MARKET_NOT_ALLOWED`);
  4) `openOrders >= maxConcurrentOrders` (`CONCURRENT_ORDERS`);
  5) `portfolio.drawdown >= maxDrawdownFraction` (`DRAWDOWN_CAP`);
  6) сумма ставок bundle `<= available` (`INSUFFICIENT_AVAILABLE`);
  7) сумма ставок bundle `<= available * maxStakeFractionOfAvailable` (`STAKE_CAP`);
  8) по каждой ноге `exposureByFixture[fixture].gross + stake <= portfolio.bankroll * maxEventExposureFraction`
     (`EVENT_EXPOSURE`; `net = gross` до `Q-0015`).
  Отказ не пишет событий; в `OrderReservationService` проверка статуса счёта
  (`ACCOUNT_STOPPED`) делается до `RiskPort.decide` под тем же локом.
- `RiskReject` дополняется `CONSTITUTION_INCOMPLETE` и `ACCOUNT_STOPPED`; существующие
  коды не переименовываются.

### 3. `StakingPolicy` per-account
- Контракт — `design/staking-policy-config.schema.json`:
  `account_id`, `descriptor{name, version}`, `params` (для `flat-fraction` —
  `fraction_of_available` строго > 0 и ≤ 1; иные плагины — объект параметров,
  валидируемый фабрикой).
- `StakingPolicyRegistry` (порт) `resolve(accountId): StakingPolicyBinding?`, где
  binding = дескриптор + `StakingPort`; `StakingPolicyFactory` создаёт экземпляр по
  дескриптору/параметрам. `FlatStakingPolicy` получает `fractionOfAvailable`
  обязательным параметром (дефолт `0.015` удаляется; он был допущением SCOPE, не
  значением политики). `descriptor.version` — версия политики в тройке сертификата;
  изменение параметров/версии = новая запись конфигурации счёта.
- Вызовы, зависящие от политики (`ReplayRunner`, `RunValidation`, `SizingStress`),
  получают `StakingPolicyRegistry` и `accountId` (или разрешённый binding);
  отсутствие политики — отказ `POLICY_NOT_CONFIGURED`, ставка не предлагается.
  `StakingContext` не меняется по составу (только свой счёт).

### 4. Версии конфигурации и асимметрия
- Append-only таблица `account_config_version` (миграция `control/2026-12-26-config-stop.sql`):
  `id UUID PK`, `account_id UUID NOT NULL FK account`, `kind TEXT CHECK IN
  ('STRATEGY','STAKING_POLICY','RISK_CONSTITUTION','DETECTOR')`, `version TEXT NOT NULL`,
  `payload JSONB NOT NULL` (для конституции/политики — по JSON Schema выше),
  `created_at TIMESTAMPTZ NOT NULL`, `effective_at TIMESTAMPTZ NOT NULL`,
  `cancelled_at TIMESTAMPTZ NULL`, `UNIQUE(account_id, kind, version)`.
  Активная версия на `at`: последняя по `created_at, id` с `cancelled_at IS NULL` и
  `effective_at <= at`.
- Операция `configureAccount` (холодная, роль `WORK`/`OWNER`, `CONFIGURE`):
  - `RISK_CONSTITUTION`: сравнение с активной; чистое ужесточение (все поля не слабее,
    хотя бы одно строже) → `effective_at = now`; чистое ослабление (все не строже,
    хотя бы одно слабее) → `effective_at = now + control_change_delay`, ожидающая
    запись отменяема; ни то ни другое → `MIXED_CONFIG_CHANGE`; равная версия
    отклоняется/идемпотентна по решению реализации (новой версии не создаёт).
  - `STRATEGY`/`STAKING_POLICY`/`DETECTOR`: новая версия всегда отложенная
    (`effective_at = now + control_change_delay`), т.к. «ужесточение» не доказуемо.
  - ужесточение/стоп отменяют все ожидающие (`cancelled_at = now`) изменения счёта.
  - `control_change_delay` хранится в cold-конфигурации (параметр, `Q-0041`); если
    для отложенной операции он не задан — отказ `CONTROL_DELAY_NOT_CONFIGURED`
    (fail closed), значение по умолчанию не подставляется. В тестах задаётся явно.
- Сертификат: любая новая активная версия (в момент `effective_at`) или изменение
  банкролла делает `PolicyTriple` другим; `CertificateAdmission` возвращает
  `CertificateStale`. Хранилище версий — `AccountConfigStore` (порт + JDBC + in-memory).

### 5. Стоп/старт и ledger-проекция ордеров
- `AccountStatus = ACTIVE | STOPPED` — отдельная таблица `account_status`
  (`account_id PK`, `status`, `changed_at`, `reason`, `pending_start_at NULL`) или
  эквивалент в `account_config_version` + `account_status`; контракт: `AccountStatusPort.statusAt(accountId, at)`.
- `ControlService.stopAccount(actorId, accountId, reason)`: роль `STOP_START`
  (OWNER/WORK), `LedgerPort.inAccountTransaction(accountId)`:
  - `status = STOPPED` (мгновенно), отмена ожидающего старта/ослаблений;
  - для всех `OpenOrder` счёта: append `OrderCancelled(now, accountId, venueId, orderId)`
    (fold освобождает остаток резерва); matched-позиции не трогаются;
  - запись в `account_stop` (как раньше для ссылки в журнале открытий);
  - после коммита — `VenuePort.cancel(handle)` для каждого отменённого ордера
    (внешний вызов не в транзакции; отказ не откатывает ledger; live-адаптеров нет).
- `OrderReservationService.checkAndReserve`: под локом якоря проверяет
  `statusAt(accountId, now) == ACTIVE`, иначе `Rejected(RiskReject.ACCOUNT_STOPPED)`;
  затем `RiskPort.decide` с новым контекстом.
- `ControlService.startAccount(actorId, accountId)`: холодная операция
  `STOP_START`; без задержки не применяется — создаёт ожидающий старт с
  `effective_at = now + control_change_delay` (при отсутствии задержки — отказ
  `CONTROL_DELAY_NOT_CONFIGURED`). До срока статус `STOPPED`; по достижении срока
  `statusAt` возвращает `ACTIVE` (без фонового планировщика — время-зависимый
  контракт; при необходимости хост вызывает applyDue). Ожидающий старт отменяется
  стопом/ужесточением мгновенно.
- Другие счета не затрагиваются: все запросы и события в разрезе `accountId`.

### 6. Активная проверка `PolicyCertificate`
- `CertificateAdmission.check(certificate: PolicyCertificate?, current: PolicyTriple)`:
  `null` → `CertificateMissing`; `certificate.isValidFor(current)` → `Admitted`;
  иначе `CertificateStale`. `validate.GateM1` продолжает выпускать сертификат на
  тройке счёта; `risk`/`staking`/`control` дают текущую тройку
  `(policyVersion, constitutionVersion, bankroll)` из активных версий и ledger.
- В paper допуск не требуется (`ADR-0007`): отсутствие сертификата не блокирует
  ставку; невалидный сертификат не принимается как допуск. Live-путь (вне сборки,
  `ADR-0013`) обязан требовать `Admitted`; тесты проверяют контракт `CertificateAdmission`
  для чужого счёта, старой тройки, смены конфигурации/банкролла.

## Risks / Trade-offs
- Смешанное изменение конституции отклоняется — две операции и явная классификация;
  зато ужесточение никогда не откладывается.
- Изменения стратегии/политики/детектора всегда с задержкой — медленнее для
  «безопасных» изменений; цена консервативности и отсутствия числового порядка.
- `Q-0014`/`Q-0041` без значений: бумажный счёт требует явной конфигурации; live
  fail-closed. Это не блокирует Gate 1, но блокирует реальные деньги.
- Стоп освобождает резерв в ledger до внешнего `cancel`; расхождение при отказе
  площадки — предмет сверки (live-адаптеров пока нет).
- `RiskContext`/`openOrders()` меняют порты и всех вызывающих (`ReplayRunner`,
  `SizingStress`, тесты) — объём правок в `exec`/`validate`.

## Migration Plan
1. ADR-0027, дельты `risk`/`staking`/`control`, схемы контрактов (эта сессия).
2. Канонические типы сертификата в `risk`; расширение `RiskReject`, `LedgerTransaction`
   (`openOrders`), тесты `LedgerFold`.
3. `RiskConstitution` + `AccountRiskGate` + `RiskContext`, миграция `risk_constitution`;
   перевод `OrderReservationService`, `ReplayRunner`, `SizingStress`, тестов.
4. `StakingPolicy` конфиг/резолвер/фабрика, миграция `staking_policy_config`;
   `FlatStakingPolicy` без дефолта; перевод вызовов.
5. `AccountConfigStore`/версии/классификация/задержка, миграция
   `control/2026-12-26-config-stop.sql`; `AccountStatus`/стоп/старт; `CertificateAdmission`;
   тесты unit + `ControlServiceIT`/ledger IT на Postgres.
6. `mvn verify`, `openspec validate --specs --strict`, архивация change, `STATE.md`.

Откат: миграции аддитивные (новые таблицы/колонки), старые заглушки удаляются после
зелёных тестов; live-пути не затрагиваются (`ADR-0013`).

## Open Questions
- `Q-0014` — числовые пороги конституции (deferred, параметр; не блокирует Gate 1).
- `Q-0041` — числовая длительность `control_change_delay` (deferred, параметр;
  не блокирует Gate 1; без значения отложенные ослабление/старт отклоняются).
- `Q-0015` — `Exposure.net = gross` до решения (не блокирует).
- `Q-0011` — определение холодного состояния (граница вызова; детектор вне среза).
