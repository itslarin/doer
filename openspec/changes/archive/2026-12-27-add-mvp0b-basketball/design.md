# Design: add-mvp0b-basketball

## Контекст

См. `proposal.md`, `ADR-0047`, `Q-0050`…`Q-0056` и сессии 62–63. Баскетбольный
срез `MVP-0b` — параллельный 3b-paper срез с собственными доменными типами,
каталогом, feed-адаптером, стратегиями, конфигами и отчётами; денежный путь
единый (`LedgerPort`, `RiskPort`/`AccountRiskGate`,
`OrderReservationService`, `StakingPolicy`), второй risk-гейт/Ledger не
создаются. Футбольные доменные правила, рынки и L3-спеки `catalog`/`feed`/
`strategy` не меняются; тонкий seam — общий `MarketKey` в денежно-рисковом
контуре и стратах валидации.

Текущая футбольная привязка, которую нужно снять: `LegIntent.market: Market`,
`RiskConstitution.allowedMarkets: Set<Market>`, `Stratum(market: Market, league)`,
enum в `RiskConstitutionJson`/`LedgerEventCodec`, `ValidationReport`/`GateM1` с
`Market.ordinal`. `Selection` (HOME/DRAW/AWAY/OVER/UNDER) пригоден для
2-way рынков баскетбола подмножеством и остаётся общим; менять его на
спортивно-специфичный тип — шире закрытого seam (`Q-0053`).

## Goals / Non-Goals

**Goals:**
- Открыть Gate 1 `MVP-0b`: дельты требований, машиночитаемые схемы, план
  реализации для домена/каталога/расчёта FT и `PUSH`, feed-адаптера и покрытия,
  контракта стратегии, исследовательского консенсусного CLV и отчёта, а также
  общего `MarketKey` в `risk`/`ledger`/`validate`.
- Зафиксировать точную каноническую грамматику `MarketKey` и семантику
  `allowed_markets` (семейство+период с wildcard линии vs конкретная линия).
- Сохранить инварианты: единый risk-гейт, закрытый банкролл, внешний сигнал —
  гипотеза, асимметрия изменений, Gate M1/`PolicyCertificate` не ослабляются,
  live физически отсутствует (`ADR-0013`), AL-1 paper.
- Зафиксировать импорт сырья Odds-API.io 2025-26 с атрибуцией CC BY 4.0 в
  следующей сессии; в этой сессии данные/код не меняются.

**Non-Goals:**
- H1/Q1–Q4, счёт по периодам, четвертные линии, `HALF_WIN`/`HALF_LOSS` —
  `Q-0055` deferred.
- Содержательная баскетбольная стратегия/фичи/гипотеза и её параметры — не
  выбираются без решения; `Q-0056` deferred. В change только контракт и
  заглушка `stub-basketball-home-ml` (`producesEvidence=false`).
- Pinnacle-совместимый источник, Gate M1 для баскетбола и баскетбольный
  `PolicyCertificate`; на выбранном архиве Gate M1 недостижим (`Q-0052`).
- Остальная генерализация ядра (событие/рынок/период/линия в общем домене,
  settlement/CLV/валидация/отчёты) — после первого сквозного прогона
  (`Q-0054`).
- Live-адаптеры, реальные деньги, новые платформы/букмекеры, изменение
  `pom.xml`/БД-миграций; импорт данных и реализация кода в этой сессии.

## Decisions

### 1. Границы capability и изоляция

Вводятся четыре новые capability (все `MVP-0b`, `ADR-0047` п. 1, 6):

| Capability | Пакет (предлагаемый) | Владеет | Не владеет |
|---|---|---|---|
| `CAP-BASKETBALL` | `com.example.doer.basketball.domain`, `...catalog` | `Period`, `BasketballMarketType`, `BasketballMarketKey`, `BasketballResult`, settlement FT/`PUSH`, каталог/алиасы NBA | ценами, результатами из архива, деньгами |
| `CAP-BASKETBALL-FEED` | `com.example.doer.basketball.feed` | CSV-адаптер Odds-API.io, provenance/атрибуция, PIT-котировки/результаты, карантин, отчёт покрытия | идентичностью событий (через каталог), стратегиями, деньгами |
| `CAP-BASKETBALL-STRATEGY` | `com.example.doer.basketball.strategy` | `BasketballStrategyPort`, `BasketballAssessment`, дескриптор, явный `basketball-strategy-config-v1`, заглушка | размером ставки, лимитами, ордерами |
| `CAP-BASKETBALL-VALIDATE` | `com.example.doer.basketball.validate` | исследовательский консенсусный CLV, paper-прогон `MVP-0b`, `basketball-validation-report-v1`, границы не-Gate M1 | решением Gate M1, сертификатом live |

Изменяются три существующие capability:
- `risk`: `MarketKey` в `LegIntent.market`, `RiskConstitution.allowedMarkets`,
  `Stratum`, `PolicyCertificate`; структурное сравнение в гейте.
- `ledger`: канонический `MarketKey` в `OrderPlaced` payload;
  `PositionSettled(payout, profit)`/fold не меняются.
- `validate`: `Stratum.market` — общий `MarketKey`; `Strata`/Holm/`GateM1`/
  сертификат не зависят от `Market.ordinal`; условия Gate M1 не меняются.

`Selection` остаётся общим enum (HOME/DRAW/AWAY/OVER/UNDER); баскетбол
использует HOME/AWAY для ML/Spread и OVER/UNDER для Totals; DRAW не
используется. `BasketballResult`, settlement, feed, каталог, стратегии и CLV
раздельные. `StakingPort.size(assessment: Assessment, context)` не меняется:
баскетбольный прогон передаёт общий `Assessment`-вью оценки (fixtureId,
selection, fairProb, edge), а рынок/линия живут в `BasketballAssessment` и
маппятся в `LegIntent.market: MarketKey`. Это сохраняет единый
`StakingPolicy` без расширения seam на сигнатуру сайзинга.

Библиотеки: существующие Kotlin/Jackson/CSV-средства сборки; новых зависимостей
в `pom.xml` и новых таблиц/миграций БД нет. Всё хранится в памяти/файлах, как
в текущем архивном прогоне.

### 2. Каноническая грамматика MarketKey и wildcard конституции

`MarketKey` — value class общего контура (`com.example.doer.shared` или
`com.example.doer.market`), каноническая строка:

    market-key = sport ":" family ":" period [ ":" params ]
    sport      = [a-z0-9][a-z0-9-]*
    family     = [a-z0-9][a-z0-9-]*
    period     = [a-z0-9][a-z0-9-]*
    params     = [-+]?[a-z0-9][a-z0-9._-]*   (конкретный ключ; без ":")
    wildcard   = "*"                         (только в allowed_markets)

Регулярное выражение конкретного ключа:
`^[a-z0-9][a-z0-9-]*:[a-z0-9][a-z0-9-]*:[a-z0-9][a-z0-9-]*(?::[-+]?[a-z0-9][a-z0-9._-]*)?$`;
разрешённого ключа конституции:
`^[a-z0-9][a-z0-9-]*:[a-z0-9][a-z0-9-]*:[a-z0-9][a-z0-9-]*(?::(?:\*|[-+]?[a-z0-9][a-z0-9._-]*))?$`
(см. `design/market-key.schema.json`). Синтаксис проверяет общий контур;
семантику допустимых значений (`sport`, `family`, `period`, канонический вид
`params`) определяет и проверяет спортивный модуль своим кодеком.

Канонические значения среза:

| Спортивный тип | Канонический `MarketKey` |
|---|---|
| Футбол `Market.X1X2` | `football:1x2:ft` |
| Футбол `Market.OU_2_5` | `football:ou:ft:2.5` |
| Баскетбол `ML/FT/null` | `basketball:ml:ft` |
| Баскетбол `SPREAD/FT/-3.5` | `basketball:spread:ft:-3.5` |
| Баскетбол `SPREAD/FT/-3.0` | `basketball:spread:ft:-3` |
| Баскетбол `TOTALS/FT/220.5` | `basketball:totals:ft:220.5` |

Линия форматируется `BigDecimal`: `stripTrailingZeros().toPlainString()`,
`-0` нормализуется в `0`; для basketball `SPREAD`/`TOTALS` линия обязательна
(целая или полуцелая, четвертные отклоняются).

`allowed_markets` в `RiskConstitution` перечисляет **семейство+период**:
- фиксированная линия может быть указана конкретно: `football:ou:ft:2.5`;
- переменная линия задаётся wildcard `*` в `params`:
  `basketball:spread:ft:*`, `basketball:totals:ft:*`;
- `basketball:ml:ft` — без `params` (линии нет), wildcard для ML не нужен.

Сравнение в `AccountRiskGate` (`MARKET_NOT_ALLOWED`) — общее структурное, без
знания вида спорта: ключ ноги конкретный (без `*`); разрешение `A` допускает
ключ `L`, если совпадают `sport`, `family`, `period` и либо `A.params == L.params`
(включая отсутствие), либо `A.params == "*"`. `RiskConstitutionJson` принимает
только строки по шаблону разрешённого ключа, отклоняет дубликаты, пустой список
и enum-имена `X1X2`/`OU_2_5`; `LegIntent`/`LedgerEventCodec` принимают только
конкретный ключ (без `*`). Невалидный ключ не подменяется.

`PolicyContract`: `Stratum(market: MarketKey, league)`, `PolicyCertificate`
несёт `admittedStrata: List<Stratum>`; сериализация страты — `{"market":
"<key>", "league": "..."}`. `Strata` сортирует по канонической строке ключа и
лиге (не по `Market.ordinal`). Футбольный `ValidationReport` сохраняет свои
записи `market` как `Market` enum (`1X2`/`OU_2_5`), но `Stratum`/`Stratum`
в сертификате и `Strata`/`GateM1` переводят `Market` → `MarketKey` на
футбольной границе (`Market.toMarketKey()`). В `validate-report.schema.json`
меняется только `$defs.Stratum.market` (строка `MarketKey`); версия
`validate-report-v1` сохраняется, старые `data/runs/` не перекодируются,
dual-format отсутствует. `GateM1` и его условия не меняются; баскетбольный
отчёт `GateM1` не вызывает.

### 3. Баскетбольный домен, FT-расчёт, PUSH и каталог

`Period` — enum с единственным значением `FT` в первом срезе (парсер/кодек
отклоняет H1/Q1–Q4/иные значения).
`BasketballMarketType` — `ML`, `SPREAD`, `TOTALS`.
`BasketballMarketKey(type, period = FT, line: BigDecimal?)`:
- `ML`: `line == null`, допустимые исходы `HOME`/`AWAY`;
- `SPREAD`: `line != null`, целая или `.5` (не четвертная); линия — handicap
  домашней команды, отрицательная означает «home отдаёт очки»; исходы
  `HOME`/`AWAY`;
- `TOTALS`: `line != null`, целая или `.5`; исходы `OVER`/`UNDER`.
Кодек баскетбольного модуля проверяет инварианты и даёт
`toMarketKey(): MarketKey`; обратный разбор в отчётах/декорировании — только
через баскетбольный кодек.

`BasketballResult(fixtureId, status, homeScore, awayScore, overtime)`:
финальный счёт включая овертайм; `shootout` не поддерживается (`true` →
карантин/отказ); счёт по периодам и regulation-счёт в первом срезе не входят.
Расчёт (`BasketballSettlement`):
- `ML`: `homeScore > awayScore` → HOME, `homeScore < awayScore` → AWAY; равный
  итог/отсутствие результата/`status != FINISHED` → нет расчёта (`PENDING`).
- `SPREAD`: `margin = homeScore + line − awayScore`; `>0` → HOME,
  `<0` → AWAY, `=0` → `PUSH`.
- `TOTALS`: `total = homeScore + awayScore`; `>` → OVER, `<` → UNDER, `=` →
  `PUSH`.
Овертайм входит во все три рынка; regulation-счёт не используется, 3 матча без
него рассчитываются по финальному счёту. `BasketballBetOutcome`: `WON`, `LOST`,
`PUSH`, `PENDING` (в первом срезе `VOID` нет; `PositionVoided` не
используется). `PUSH` в Ledger — `PositionSettled(payout = stake, profit = 0)`;
это возврат ставки, не убыток; `LedgerFold` уже совместим и не меняется.

Каталог NBA — собственный модуль баскетбольного среза:
- `TeamId`/`FixtureId` — общие примитивы; канонический справочник 30 команд
  NBA и алиасов (`home_team`/`away_team` из архива, нормализация trim/exact)
  принадлежит баскетбольному каталогу;
- событие уникально по `(league = NBA, date, homeTeamId, awayTeamId)`;
  `FixtureId` детерминированно выводится из `event_id` архива (например
  `nba-2025-26-<event_id>`) и не меняется при повторной загрузке;
- неизвестная/пустая/неоднозначная команда → карантин `IDENTITY_UNRESOLVED`;
  fuzzy/probabilistic сопоставление в первом срезе не используется (имена в
  архиве консистентны, пороги `Q-0042` не требуются);
- каталог не владеет ценами и результатами.

### 4. Сырьё, адаптер, PIT и покрытие

**Импорт (следующая сессия после Gate 1).** Сырьё хранится без изменений в
`data/basketball/odds-api-io-2025-26/`: `events.csv`, `closing_odds.csv`,
`coverage.csv`, `DATA_DICTIONARY.md`, `LICENSE.txt`, а также `README.md`,
`ATTRIBUTION.md`, `sha256sums.txt`. Обязательная атрибуция в README/ATTRIBUTION
и в каждом отчёте/манифесте: «Closing odds data from Odds-API.io
(https://odds-api.io/historical-odds-api), licensed under CC BY 4.0.»
Метаданные: источник Odds-API.io Historical Closing Odds Sample 2025-26,
HuggingFace `odds-api-io/historical-closing-odds-sample` v1.1.0, лицензия
CC BY 4.0. Факты архива (сессия 63): 963 матча NBA (2025-12-09…2026-06-14),
23 047 строк closing odds, 10 букмекеров, Pinnacle отсутствует, 41 матч с OT,
3 пропуска regulation-счёта, `shootout` всегда `false`, линии только целые/`.5`;
`ML` 8 290 строк/961 событие, `Spread` 7 459/962, `Totals` 7 298/963.

**Схема CSV.** `events.csv`: `event_id, sport, league, league_slug, season,
kickoff_utc, home_team, away_team, home_score, away_score, home_score_regulation,
away_score_regulation, overtime, shootout, result`. `closing_odds.csv`:
`event_id, sport, league, league_slug, season, kickoff_utc, home_team, away_team,
home_score, away_score, result, bookmaker, market, line, price_home, price_draw,
price_away, price_over, price_under`. Набор колонок сверяется с data dictionary;
отсутствие/лишняя/неизвестная колонка → отказ загрузки файла целиком до записи.
Отбираются только `sport=Basketball`, `league=NBA`, `league_slug=usa-nba`,
`season=2025-26`; остальные строки учитываются как отфильтрованные.

**Нормализация.**
- `ML`: `line` пустая; `price_home`, `price_away` > 1; `price_draw`,
  `price_over`, `price_under` пустые (иначе `UNEXPECTED_SELECTION`).
- `Spread`: `line` — handicap домашней команды (отрицательный допустим),
  `price_home`, `price_away` > 1; остальные ценовые поля пустые.
- `Totals`: `line` — линия тотала (целая/`.5`), `price_over`,
  `price_under` > 1; остальные пустые.
- Коэффициенты > 1; overround полного 2-way набора в `[1.0, 1.25]`
  (конвенция `REQ-FEED-006`); неполный/невалидный набор → карантин
  `INCOMPLETE_TWO_WAY_QUOTE`/`ODDS_OUT_OF_RANGE`/`OVERROUND_IMPLAUSIBLE`.
- Линия не целая/`.5` (например, четвертная или иная дробь) → карантин
  `UNSUPPORTED_LINE`; пустая/нечисловая линия для Spread/Totals → карантин.
- `events.csv`: финальный счёт и `result` (`home`/`away`; `draw` для NBA
  недопустим); несовпадение счёта и `result` или с итогом — карантин
  `RESULT_INCONSISTENT`; `shootout=true` — `SHOOTOUT_UNSUPPORTED`; нет
  финального счёта — `RESULT_INVALID`; дубликат `event_id` или ключа
  `(event_id, bookmaker, market)` — `DUPLICATE_KEY`. Повторная загрузка того
  же сырья идемпотентна по `(file_id, sha256, parserVersion)`.
- `overtime` сохраняется флагом результата; regulation-счёт читается, но
  отсутствие не мешает.

**PIT.** Закрывающая котировка нормализуется с `Snapshot.CLOSING`,
`asOf = kickoff_utc`, `asOfKnown = true`, `parserVersion = basketball-odds-api-v1`;
снимок `PREMATCH` не создаётся и не интерполируется. Котировка доступна только
при `asOf <= T`; до `kickoff` закрытия нет. Результат раскрывается не раньше
`kickoff + settlement_offset_hours`; offset задаётся явно в конфигурации
прогона/отчёта, значение по умолчанию в коде не подставляется; до срока
результат `PENDING`. Считанные из `closing_odds` счёт/результат не должны
просвечивать через котировки. Потоки котировок и результатов раздельны.

**Покрытие и консенсус-пригодность.** Отчёт
`basketball-coverage-report-v1` (`design/basketball-coverage-report.schema.json`)
включает `dataset` (имя, версия, URL, лицензия, атрибуция), `rows` по
сезону × рынку × букмекеру (включая нулевые строки всех 10 букмекеров для
каждого из 3 рынков), `consensus` по сезону × рынку и `exclusions` по
сезону × рынку × причине (`FEWER_THAN_3_BOOKMAKERS_ON_SAME_LINE`,
`INCOMPLETE_TWO_WAY_QUOTE`). Группа эталона = событие + `BasketballMarketKey`
(та же линия; ML — без линии) + полная 2-way котировка; минимум 3 различных
букмекера. Котировки с разными линиями не смешиваются. В группу входят все
букмекеры с полной котировкой на эту линию; взятый букмекер из группы не
исключается (буквальное «≥3 букмекеров на той же линии»). Покрытие считается
из принятых строк, а не из `coverage.csv`; `limited_coverage = excluded_share > 0`.
Pinnacle не требуется.

### 5. Стратегия: контракт, явная конфигурация и заглушка

`BasketballStrategyPort.assess(fixtureId, quotes, asOf) -> BasketballAssessment?`;
`StrategyDescriptor`-совместимый дескриптор
`(name, version, producesEvidence)`; `BasketballAssessment(fixtureId, market:
BasketballMarketKey, selection: Selection, fairProb, edge)`; `edge = fairProb ×
odds_taken − 1`. Оценка не содержит ставки, лимитов, ордеров. Стратегия
получает только PIT-котировки (`BasketballQuote`) и `asOf`; фичи/модель в
первом change не определяются (`Q-0056`).

`basketball-strategy-config-v1` (`design/basketball-strategy-config.schema.json`):
`descriptor{name, version}`, `quote_bookmaker`, `params` (для заглушки —
`{}`), `additionalProperties=false`; поле `produces_evidence` запрещено;
значений по умолчанию нет. Неизвестное имя/невалидные поля отклоняются до
загрузки архива и до создания каталога вывода. В change входит единственная
реализация `stub-basketball-home-ml` с `producesEvidence=false`: при наличии
полной ML-котировки выбранного `quote_bookmaker` возвращает HOME с
`fairProb = 1/odds`, `edge = 0`; при отсутствии — `null`. Заглушка служит для
сквозной проверки seam/paper-пути, отчёт явно помечает её «не доказательство»;
содержательная модель/фичи — отдельный change после решения `Q-0056`.

### 6. Исследовательский CLV, paper-прогон и отчёт

**Снятие маржи и консенсус.** `BasketballMarginRemoval` (в баскетбольном
модуле) считает 2-way fair-вероятности по тем же формулам, что
`validate.domain.MarginRemoval`: `q_i = 1/o_i`, `S = Σ q_i`; proportional
`p_i = q_i/S`; Shin `p_i(z) = (sqrt(z² + 4(1−z)q_i²/S) − z) / (2(1−z))`,
`z ∈ [0,1)` — бисекция до `1e-12`, проверка `Σp_i ≈ 1` и `p_i ∈ (0,1]`;
невалидный корень → `null` (без суррогата). Для каждой полной 2-way котировки
букмекера считаются оба метода. Группа эталона — `(eventId, BasketballMarketKey)`
с полной 2-way котировкой ≥3 различных букмекеров. Консенсусная fair-вероятность
исхода/метода — равновесное среднее fair-вероятностей букмекеров группы.
`CLV_bet,method = odds_taken × p_consensus(method, selection) − 1`. Агрегат по
страте `season × market` (рынок без линии для агрегата; группы всё равно по
линии) — равновесное среднее по ставкам, отдельно Shin/proportional; 95%-й
кластерный bootstrap по событиям (единица — событие, все ставки события вместе;
seed/replicates — явные параметры прогона, записываются в отчёт). Знак
агрегированного CLV Shin и proportional в страте обязан совпадать; при
расхождении `clv_sign_consistent=false`, вывод о крае не формируется, методы не
усредняются и «лучший» не выбирается. Ставка без полной группы (<3 книг на той
же линии или неполная котировка) исключается только из CLV, остаётся в ROI и
обороте полной выборки. Покрытие/исключения — по сезону × рынку. Отчёт помечает
`clv_basis=RESEARCH_CONSENSUS`, `research_only=true`, `gate_m1_evidence=false`.
Это не Gate M1: `REQ-VALIDATE-001/006` (Pinnacle, запрет `MARKET_AVG`) не