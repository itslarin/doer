# add-mvp0b-basketball

## Why
Решения по баскетбольному срезу `MVP-0b` приняты (`ADR-0047`: FT-only, архив
Odds-API.io 2025-26 CC BY 4.0, расчёт FT/push, исследовательский консенсусный CLV,
общий `MarketKey`), но в `openspec/specs/` нет ни одной capability `MVP-0b`.
Текущий денежно-рисковый контур и страты валидации футбольно-специфичны
(`Market`/`Market.ordinal`), поэтому баскетбольный paper-срез нельзя реализовать
без тонкого seam. Gate 1 `MVP-0b` не открыт: нужны дельты требований,
машиночитаемые контракты/схемы и план реализации.

## What Changes
- **Общий `MarketKey`** в денежно-рисковом контуре и стратах валидации
  (`Q-0053`): каноническая спортивно-нейтральная строка
  `<sport>:<family>:<period>[:<params>]` в `LegIntent`,
  `RiskConstitution.allowedMarkets`, `Stratum`/`PolicyCertificate`,
  `LedgerEventCodec` и стратах `CAP-VALIDATE`; `allowed_markets` разрешает
  семейство+период с wildcard `*` по `params` (линии); обратная совместимость
  enum-формата не поддерживается, тесты/фикстуры обновляются.
- **Новая capability `basketball`**: собственные `Period`, `BasketballMarketType`,
  `BasketballMarketKey`, `BasketballResult`, каталог NBA/алиасы, расчёт FT-рынков
  (`ML` 2-way, `SPREAD` handicap домашней команды, `TOTALS`) по финальному счёту
  включая OT, `PUSH` → `PositionSettled(payout=stake, profit=0)`, маппинг ключа в
  `MarketKey` на границе (`Q-0051`).
- **Новая capability `basketball-feed`**: адаптер сырья Odds-API.io 2025-26
  (`events.csv`/`closing_odds.csv`, только NBA), provenance, обязательная
  атрибуция CC BY 4.0, PIT-снимок `CLOSING` с `asOf=kickoff`, карантин и
  отчёт покрытия/консенсус-пригодности `basketball-coverage-report-v1`.
- **Новая capability `basketball-strategy`**: собственный порт/дескриптор/оценка
  стратегии, явный `basketball-strategy-config-v1` без дефолтов и
  `produces_evidence`, честный `producesEvidence`; в этом change — только
  контракт и заглушка `stub-basketball-home-ml` (`producesEvidence=false`) для
  сквозного paper-прогона; содержательная модель/фичи/параметры — `Q-0056`.
- **Новая capability `basketball-validate`**: исследовательский консенсусный CLV
  `MVP-0b` (≥3 букмекера на одной линии, Shin основной + proportional контроль,
  равновесное среднее, знак совпадает; ставки без эталона вне CLV, но в ROI;
  покрытие и исключения по сезонам/рынкам), paper-прогон через единый денежный путь
  (`LedgerPort`, `RiskPort`/`AccountRiskGate`, `OrderReservationService`,
  `StakingPolicy`), отчёт `basketball-validation-report-v1` с `PUSH`;
  метрика явно не Gate M1, `PolicyCertificate` не выдаётся.
- **Дельты существующих capability**: `risk` (`REQ-RISK-004` — `MarketKey` в
  конституции/гейте/стратах), `ledger` (`REQ-LEDGER-008` — канонический
  `MarketKey` в `OrderPlaced`), `validate` (`REQ-VALIDATE-014` —
  спортивно-нейтральные страты и `MarketKey` в `Strata`/`GateM1`/
  `PolicyCertificate`).
- **Машиночитаемые контракты** в `design/`: `market-key.schema.json`,
  обновлённые `risk-constitution.schema.json`/`validate-report.schema.json`,
  `basketball-coverage-report.schema.json`,
  `basketball-validation-report.schema.json`,
  `basketball-strategy-config.schema.json`.

## Capabilities
### New Capabilities
- `basketball`: доменные типы, канонический ключ, каталог NBA, расчёт FT и `PUSH`.
- `basketball-feed`: адаптер архива Odds-API.io, PIT и покрытие консенсуса.
- `basketball-strategy`: контракт/конфиг баскетбольной стратегии и заглушка.
- `basketball-validate`: исследовательский CLV, paper-прогон и отчёт `MVP-0b`.

### Modified Capabilities
- `risk`: `ADDED REQ-RISK-004` — `MarketKey` в конституции, гейте, `Stratum`/
  `PolicyCertificate`.
- `ledger`: `ADDED REQ-LEDGER-008` — канонический `MarketKey` в событиях ledger.
- `validate`: `ADDED REQ-VALIDATE-014` — `MarketKey` в стратах валидации.

## Impact
- Спецификации: дельты `risk`, `ledger`, `validate` и четыре новые capability
  в этом change; основные спеки синхронизируются при архивировании после
  реализации.
- Документы: `ADR-0047`, `docs/questions.md` (`Q-0056`), `docs/STATE.md`,
  `docs/04-capability-map.md`, сессия 64.
- Код (следующая сессия, после apply): общий `MarketKey` в `shared`/`risk`/
  `ledger`/`validate` и футбольных вызовах; новые пакеты
  `com.example.doer.basketball.*`; обновление футбольных тестов/фикстур под
  `MarketKey`. `pom.xml` не требует новых зависимостей; БД/миграции не
  меняются; live-адаптеры отсутствуют (`ADR-0013`).
- Данные: сырьё Odds-API.io 2025-26 и атрибуция CC BY 4.0 импортируются в
  `data/basketball/odds-api-io-2025-26/` в следующей сессии после Gate 1; в этой
  сессии данные в репозиторий не добавляются.
- Вне среза: H1/Q1–Q4 и четвертные линии (`Q-0055`), содержательная модель/фичи
  баскетбольной стратегии (`Q-0056`), Pinnacle-совместимый источник и Gate M1 для
  баскетбола, остальная генерализация (`Q-0054`), live, реальные деньги.
