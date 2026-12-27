# Tasks: add-mvp0b-basketball

## 1. Артефакты change и контракты (сессия 64)

- [x] 1.1 Создать proposal, design, tasks, дельты `risk`/`ledger`/`validate` и новые capability `basketball`, `basketball-feed`, `basketball-strategy`, `basketball-validate`.
- [x] 1.2 Зафиксировать машиночитаемые схемы в `design/`: `market-key.schema.json`, `risk-constitution.schema.json`, `validate-report.schema.json`, `basketball-coverage-report.schema.json`, `basketball-validation-report.schema.json`, `basketball-strategy-config.schema.json`.
- [x] 1.3 Зарегистрировать `Q-0056` (содержательная баскетбольная стратегия/фичи/параметры), обновить `ADR-0047`/`STATE.md`/`04-capability-map.md`/`questions.md` и сессию 64.
- [x] 1.4 Проверить `openspec validate add-mvp0b-basketball --strict` и `openspec validate --specs --strict` (до реализации код/спеки/данные не менять).

## 2. Общий MarketKey в денежно-рисковом контуре и стратах

- [ ] 2.1 Ввести общий value class `MarketKey` (каноническая строка `sport:family:period[:params]`) с проверкой грамматики, запретом `*` в конкретном ключе, разбором сегментов без спортивной семантики; unit-тесты на валидные/невалидные ключи и канонические примеры.
- [ ] 2.2 Перевести `LegIntent.market`, `RiskConstitution.allowedMarkets`, `RiskConstitutionJson`, `AccountRiskGate` (`MARKET_NOT_ALLOWED`), `Stratum.market`, `PolicyCertificate.admittedStrata` на `MarketKey`; реализовать структурное сравнение exact/wildcard `*` в `allowed_markets`; отклонять legacy enum `X1X2`/`OU_2_5`.
- [ ] 2.3 Добавить футбольный маппинг `Market.toMarketKey()` (`football:1x2:ft`, `football:ou:ft:2.5`) на границе футбольных вызовов; обновить `ReplayRunner`, `ArchiveRunner`, `RunValidation`, `ValidationReportBuilder`, `CoverageReport`/`GateM1`/`ValidationReportJson` и тестовые фикстуры под `MarketKey`/`Stratum`.
- [ ] 2.4 Перевести `Strata`/Holm/`GateM1` на каноническую сортировку `Stratum` по строке `MarketKey` и лиге (убрать `Market.ordinal`); обновить `validate-report.schema.json` (только `$defs.Stratum.market` → `MarketKey`); условия Gate M1/CLV/стресса не менять.
- [ ] 2.5 Перевести `LedgerEventCodec` `ORDER_PLACED` payload `leg.market` на канонический `MarketKey`; декодирование отклоняет старый enum/wildcard/невалидную строку; `PositionSettled`/`PositionVoided`/`LedgerFold` не менять; тесты round-trip и отказа.
- [ ] 2.6 Обновить все футбольные тесты/фикстуры и договорные тесты схем (`risk-constitution.schema.json`, `validate-report.schema.json`) под новый контракт; убедиться, что старые enum-значения не декодируются; `mvn test` зелёный.

## 3. CAP-BASKETBALL: домен, ключ, расчёт и каталог

- [ ] 3.1 Реализовать `Period` (только `FT`), `BasketballMarketType` (`ML`, `SPREAD`, `TOTALS`), `BasketballMarketKey(type, period, line)` с инвариантами (ML без линии; Spread/Totals целая/`.5`, не четвертная; исходы по рынку; без DRAW), каноническим форматированием линии и `toMarketKey()`; отклонять H1/Q1–Q4/иные периоды, quarter lines, неверные исходы.
- [ ] 3.2 Реализовать `BasketballResult` (финальный счёт включая OT, флаг OT; `shootout` не поддерживается) и `BasketballSettlement`: `ML` 2-way, `SPREAD` `home+line`, `TOTALS` сумма против линии; OT во всех рынках; равный итог/нет результата/`status != FINISHED` → `PENDING` без догадки; исходы `WON`/`LOST`/`PUSH`/`PENDING`; `PUSH` → `PositionSettled(payout=stake, profit=0)` (не `PositionVoided`).
- [ ] 3.3 Реализовать собственный каталог NBA: 30 команд/алиасы из архива (trim/exact, без fuzzy), `TeamId`, событие по `(NBA, date, homeTeamId, awayTeamId)`, детерминированный `FixtureId` из `event_id`, карантин `IDENTITY_UNRESOLVED`; каталог не хранит цены/результаты.
- [ ] 3.4 Unit-тесты домена/каталога: маппинг ключей в `MarketKey`, OT во всех трёх рынках, push на целых линиях, half-line без push, quarter line reject, missing/tie result → PENDING, unknown/ambiguous team → карантин.

## 4. CAP-BASKETBALL-FEED: сырьё, PIT, покрытие

- [ ] 4.1 Импортировать сырьё Odds-API.io Historical Closing Odds Sample 2025-26 v1.1.0 в `data/basketball/odds-api-io-2025-26/` без изменений: `events.csv`, `closing_odds.csv`, `coverage.csv`, `DATA_DICTIONARY.md`, `LICENSE.txt`; добавить `README.md`, `ATTRIBUTION.md` (точный текст атрибуции Odds-API.io/CC BY 4.0), `sha256sums.txt`.
- [ ] 4.2 Реализовать CSV-адаптер `basketball-odds-api-v1`: фильтр `sport=Basketball`, `league=NBA`, `league_slug=usa-nba`, `season=2025-26`; строгая сверка колонок `events.csv` (15) и `closing_odds.csv` (18) с data dictionary; отказ всего файла при неизвестной/неполной схеме; идемпотентность по sha256; провенанс.
- [ ] 4.3 Реализовать нормализацию котировок и результатов: `ML`/`Spread`/`Totals` → `BasketballMarketKey`+`Selection`, `Snapshot.CLOSING`, `asOf=kickoff_utc`, `asOfKnown=true`, `parserVersion=basketball-odds-api-v1`, без PREMATCH/интерполяции; двухсторонняя проверка цен (odds >1, overround 1.0–1.25, пустые лишние колонки), линии только целые/`.5`, `shootout=true`/несовпадение счёта/дубликаты → карантин с типизированной причиной; regulation-счёт не используется и его пропуск (3 матча) допустим.
- [ ] 4.4 Реализовать PIT-хранилище `BasketballQuote`/`BasketballResult`: котировки доступны только при `asOf <= T` (до kickoff закрытия нет); результат раскрывается не раньше `kickoff + settlement_offset_hours` (offset — явный параметр без дефолта); потоки котировок/результатов раздельны, счёт из `closing_odds` не просвечивает через котировки; тесты на отсутствие утечки.
- [ ] 4.5 Реализовать `basketball-coverage-report-v1` по `design/basketball-coverage-report.schema.json`: `rows` сезон×рынок×букмекер (включая нулевые для всех 10 книг × 3 рынков), `consensus` сезон×рынок (группа событие+`BasketballMarketKey` с полной 2-way котировкой ≥3 различных букмекеров), `exclusions` по причинам, `dataset` provenance/атрибуция, детерминированная сортировка; тесты на разные линии у книг, нулевое покрытие, отсутствие Pinnacle.

## 5. CAP-BASKETBALL-STRATEGY: порт, конфиг и заглушка

- [ ] 5.1 Реализовать `BasketballStrategyPort`, `BasketballAssessment` (fixtureId, market, selection, fairProb, edge), дескриптор `(name, version, producesEvidence)`; отдельно от футбольного `StrategyPort`, без ставки/лимитов/ордеров; адаптер к общему `Assessment` для `StakingPolicy.size`.
- [ ] 5.2 Реализовать `BasketballStrategyConfigJson` (`basketball-strategy-config-v1`): явные `descriptor{name,version}`, `quote_bookmaker`, `params`; без дефолтов и `produces_evidence`; неизвестное имя/лишние поля/невалидные значения отклоняются до загрузки архива и до создания каталога вывода.
- [ ] 5.3 Реализовать заглушку `stub-basketball-home-ml` (`producesEvidence=false`): HOME на ML по полной котировке выбранного `quote_bookmaker` с `fairProb=1/odds`, `edge=0`; `null` без полной котировки; тесты на честный `producesEvidence`, отказ конфигурации и round-trip.

## 6. CAP-BASKETBALL-VALIDATE: CLV, paper-прогон, отчёты

- [ ] 6.1 Реализовать баскетбольное 2-way снятие маржи (Shin основной, proportional контроль) по формулам `MarginRemoval`/ADR-0012 и консенсусный CLV: группа событие+`BasketballMarketKey` (та же линия) с полной 2-way котировкой ≥3 различных букмекеров, все книги группы, равновесное среднее fair-вероятностей; CLV по обоим методам; равновесный агрегат; знак Shin/proportional по страте обязан совпадать (`clv_sign_consistent`); без полной группы — исключение только из CLV; покрытие/исключения по сезону×рынку.
- [ ] 6.2 Реализовать paper-раннер `BasketballArchiveRunner`/`BasketballArchiveRunCli`: явные параметры (сырьё, стратегия, `RiskConstitution` JSON, `StakingPolicy` по имени/параметрам, счёт/банкролл, сезоны, offset, seed/replicates, версии, выход); решение на `kickoff`; путь `StakingPolicy` → `AccountRiskGate` (in-memory `RiskConstitutionStore`, не `MinimalRiskGate`) → `OrderReservationService` → `PaperVenue` → `InMemoryLedger`; `LegIntent.market = BasketballMarketKey.toMarketKey()`; расчёт на `kickoff + offset`; push → `PositionSettled(payout=stake, profit=0)`.
- [ ] 6.3 Реализовать `basketball-validation-report-v1` по `design/basketball-validation-report.schema.json`: provenance/атрибуция, input/configuration, replay summary (`won/lost/push/pending`, turnover/pnl/roi), CLV по season×market×method с cluster bootstrap по событиям, `clv_sign_consistent`, ROI rows (`ALL_MATCHES`/`CLV_COVERED`, пул reference_only), coverage/exclusions, `quarantined_rows`; `research_only=true`, `gate_m1_evidence=false`, `certificate=null`; детерминированная сортировка и воспроизводимость по seed; запись `basketball-validation-report.json`, `basketball-coverage-report.json`, `source/` с sha256.
- [ ] 6.4 Integration-тесты: сквозной paper-прогон на тестовом фрагменте архива/полном архиве; PUSH в turnover/pnl/ROI; отказ рынка `MARKET_NOT_ALLOWED` без резерва/событий Ledger; исключение ставок без группы только из CLV; расхождение знака отклоняет вывод о крае; отсутствие `PolicyCertificate`/Gate M1/live.
- [ ] 6.5 Paper-прогон на импортированном архиве Odds-API.io 2025-26 с заглушкой (`producesEvidence=false`): сохранить отчёты в `data/basketball/runs/<UTC timestamp>/` (новая версия не перезаписывает прошлую); зафиксировать ключевые числа (события, ставки, `PUSH`, ROI, покрытие CLV, исключения) и явную пометку «исследовательский, не доказательство, не Gate M1».

## 7. Синхронизация и проверки

- [ ] 7.1 Синхронизировать дельты в `openspec/specs/risk/spec.md`, `ledger/spec.md`, `validate/spec.md` и создать основные спеки `basketball`, `basketball-feed`, `basketball-strategy`, `basketball-validate` при архивировании change.
- [ ] 7.2 Обновить `docs/STATE.md`, `docs/04-capability-map.md`, `docs/questions.md` (`Q-0056`), `ADR-0047` («где реализовано/обеспечено»), `data/basketball/README.md` (атрибуция/лицензия) и запись сессии реализации; зафиксировать, что Gate M1/Pinnacle-эталон/футбольные отчёты не изменены и live отсутствует.
- [ ] 7.3 Запустить `mvn clean verify` (unit + IT, 0 failures/errors), `openspec validate --specs --strict` и `openspec validate add-mvp0b-basketball --strict`; проверить `git diff --check` и что сырьё/атрибуция соответствуют `data/basketball/odds-api-io-2025-26/`.