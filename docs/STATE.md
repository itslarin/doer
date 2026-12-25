---
id: STATE
updated: 2026-12-25
---

# Где мы

**Фаза:** `add-feed` архивирован (`2026-12-25-add-feed`), основная спека —
`openspec/specs/feed/spec.md` (7 требований, `--strict` зелёная). Выбран следующий срез —
`CAP-VALIDATE` (CLV-метрика и допуск gate M1). Модель множества счетов зафиксирована
(`ADR-0017`, `add-accounts`): счёт — изолированный закрытый банкролл, словарь/порты/схема
переведены в разрез счёта. Расхождения документов сессии 07 закрыты; `Q-0037` закрыт
(`ADR-0021`): источник котировки — `BookmakerId`, `VenueId` — площадка исполнения.
Модель счетов дополнена: роли/доступ (`ADR-0022`, `Q-0036` закрыт) и механизм барьеров
открытия (`ADR-0023`, `Q-0035` закрыт; числовые значения — `Q-0038`).
Строится тонкий сквозной скелет: порты и доменный словарь в коде, схема БД (Liquibase) —
первый срез. Ledger-адаптер поверх схемы реализован (append под `FOR UPDATE` якоря
счёта, fold проекций по `accountId`); миграции проверены на чистом Postgres
(Testcontainers). Семантика свёртки исполнения тонкого скелета зафиксирована в
`LedgerFold` и вынесена в `Q-0039` до Gate 1.
Срез данных: `ExactMatchCatalog`; `CsvFeedAdapter` (схемы `BB_2015_2019`/`AVG_2019_PLUS`,
1X2 и OU_2_5, PREMATCH/CLOSING, Pinnacle closing), `SourceFileStore` (sha256 и версии),
`LoadArchive` (резолв через CATALOG, карантин, идемпотентность, повторный разбор),
`InMemoryFeedStore` (`PricePort`/`HistoryPort`, PIT). Время архива — `Europe/London`,
пустой `Time` — консервативно 23:59 (допущение, `Q-0040`). Отчёт покрытия
`BuildCoverageReport` (`CoverageRow`, `clv_eligible`, доля исключённых из CLV по каждому
сезону) и первый replay завершённого сезона: `PaperVenueAdapter` (paper, полный fill по
`minOdds`, нулевые комиссии), `StubStrategy` (`producesEvidence=false`),
`FlatStakingPolicy`, `MinimalRiskGate`, `ReplayClock`, `ReplayRunner`/`ReplayReport`
(ставки, P&L, ROI/CLV-скелет, пометка «не доказательство»), `ReplaySmokeIT` на Postgres.
CLV-метрика (Shin) и допуск — вне текущего среза.
**Продукт:** автономная система ставок на события. Защита = полнота делегирования.
**Режим:** AL-1 paper. Реальные деньги под gate M1; live-адаптеры физически вне сборки (`ADR-0013`).
**Стек:** Kotlin + Spring Boot 4 + Modulith, Postgres, Liquibase. Тест границ зелёный.

## Зрелость артефактов
| Артефакт | Статус | Maturity |
|---|---|---|
| `00-vision.md` | draft | L1 |
| `01-scope.md` | draft | L1 |
| `02-glossary.md` | draft | L1 |
| `03-domain-model.md` | draft | L1 |
| `journeys/J-01…J-08` | draft | L1 |
| `04-capability-map.md` | draft | L1 |
| `05-nfr.md` | draft | L1 (числа ждут Q-0005, Q-0038 и др.) |
| `research/venue-economics.md` | accepted | L2 |
| `openspec/specs/feed/spec.md` | accepted (7 требований; change `add-feed` архивирован 2026-12-25) | L2 |
| `openspec/changes/archive/2026-12-25-add-feed/` | archived (37/37 задач; delta и design сохранены) | L2 |
| `openspec/changes/add-accounts/` | draft (28/35 задач; спеки + задачи; `--strict` зелёный) | L2 |
| `docs/adr/` | 23 файла, ADR-0001…0023 (`ADR-0006` superseded) | L1–L2 |
| код: `shared`, порты, `db/changelog`, `ledger`-адаптер/`LedgerFold`, `catalog`/`feed` (CSV + PIT, coverage), `exec` (paper), `strategy`/`staking`/`risk` (заглушки скелета), replay | есть, собирается, тесты проходят (включая Testcontainers Postgres) | — |

## Ключевые числа (RES-01)
27 997 матчей · маржа рынка 5.51%, Pinnacle 3.13% · sd движения линии 0.0765 ·
CLV: 225 ставок при крае 1% (vs 38 416 по ROI). Валидация только по ROI невозможна.

## Решения
| ID | Суть | Статус |
|---|---|---|
| ADR-0001…0005 | единый risk-гейт; ввод=данные; сигнал=гипотеза; асимметрия изменений; прибыль на горизонте | accepted |
| ADR-0006…0009 | глобальный закрытый конверт (superseded `ADR-0017`); StakingPolicy-плагин+сертификат; Order/Fill/Position+append-only; механизм вместо запрета | superseded / accepted |
| ADR-0010 | gate M1: CLV первична, ROI подтверждающая | accepted |
| ADR-0011 | эталонные цены backtest + execution haircut | accepted |
| ADR-0012 | снятие маржи: Shin + proportional-контроль + устойчивость знака | accepted |
| ADR-0013 | live-адаптеры физически отсутствуют в сборке | accepted (профиль `-Plive` закомментирован, артефакта нет) |
| ADR-0014 | мультиплощадочные швы (VenueId, BookmakerId для котировок, BundleId, net/gross, ClockPort, FeeModel) | accepted (реализованы в портах; `BookmakerId` — `ADR-0021`) |
| ADR-0015 | инверсия: сначала тонкий исполнитель, стратегии проверяются на нём | accepted |
| ADR-0016 | PK — uuidv7 из приложения; `commit_seq` — глобальный штамп фиксации (порядок гарантирован в потоке счёта); append под `FOR UPDATE` на якоре счёта (уточнён `ADR-0017`) | accepted |
| ADR-0017 | счёт — изолированный закрытый банкролл: свой genesis `EnvelopeOpened`, правила/сайзинг/сертификат/отчётность на счёт; запрет пополнения и переводов между счетами | accepted |
| ADR-0018 | открытие счёта после исчерпания — только холодная операция с отдельной ролью открытия и барьерами; произвольное число одновременно открытых счетов; исчерпание одного не останавливает другие | accepted |
| ADR-0019 | открытие счёта — холодная provisioning-операция вне `NFR-05`/M2; требует отдельной роли открытия, роли открытия и работы могут различаться по счетам; ролевая модель — `ADR-0022` | accepted |
| ADR-0020 | gate M1, `PolicyCertificate` и цель M4 — на счёт: у каждого счёта своя история, ожидания и критерии; доказательство и сертификат не переносятся между счетами | accepted |
| ADR-0021 | источник котировки — `BookmakerId` (`Quote.bookmakerId`, `PricePort.latest(bookmakerId)`), `VenueId` — площадка исполнения; закрывает `Q-0037` | accepted |
| ADR-0022 | роли и доступ: `User` + `Role` + `AccountMembership` (`OWNER`/`WORK`/`VIEW`), право `ACCOUNT_OPEN` — глобальное вне членства; закрывает `Q-0036` | accepted (требования; реализация — `CAP-CONTROL`) |
| ADR-0023 | барьеры открытия счёта — проверяемый механизм + холодная конфигурация, журнал открытий отдельно от касаний; закрывает `Q-0035`, числа — `Q-0038` | accepted (требования; реализация — `CAP-CONTROL`/`CAP-REPORT`) |

## Открытые вопросы (реестр в `questions.md`)
Блокеров текущего среза нет. Срез `CAP-VALIDATE`: до Gate 1 закрыть/оформить
**Q-0028/29/25** (lookback, момент расчёта, выборка без эталонной котировки Pinnacle);
**Q-0005** — таблица «Числа, которых здесь нет» в `05-nfr.md` (каркас создан 2026-12-15);
**Q-0022** — граница транзакции check-and-reserve (спека `CAP-LEDGER`);
**Q-0040** — часовой пояс и пустое `Time` архива (в скелете `Europe/London` и 23:59;
проверка до Gate 1 `CAP-VALIDATE`/live, не текущий срез).
По модели счетов: **Q-0035** закрыт (`ADR-0023`; механизм барьеров и холодная
конфигурация; числа — **Q-0038**), **Q-0036** закрыт (`ADR-0022`; `User` + `Role` +
`AccountMembership`). Открыт **Q-0038** — числовые значения параметров барьеров
(`max_openings`, `opening_window`, `min_interval`, `post_stop_delay`, `min_genesis_amount`);
блокирует live/gate M1, не текущий срез. Открыт **Q-0039** — семантика свёртки Ledger
для событий исполнения (`filled` инкремент/итог, резерв при fill/отмене, `available(venue)`
при `FUNDS_ALLOCATED`, `Exposure.net`); в тонком скелете принята явная модель в
`LedgerFold`, блокирует Gate 1 `CAP-LEDGER`/`CAP-EXEC`, не текущий срез. Ранее закрыты: `Q-0031` (`ADR-0017`), `Q-0032`
(`ADR-0018`), `Q-0033` (`ADR-0020`), `Q-0034` (`ADR-0019`), `Q-0037` (`ADR-0021`).

## Следующая сессия
**Срез:** `CAP-VALIDATE` (Gate 1 до кода; Gate M1 — только после CLV out-of-sample > 0,
`ADR-0010`, `ADR-0020`).
**Цель:** спека `CAP-VALIDATE`: CLV-метрика (Shin первичная + proportional-контроль +
устойчивость знака, `ADR-0012`), допуск gate M1, lookback и момент расчёта, обработка
выборки без эталонной котировки Pinnacle; закрыть/явно оформить `Q-0028`, `Q-0029`,
`Q-0025` и проверить `Q-0040`.
**Exit:** решения по открытым вопросам CLV-контура зафиксированы в `questions.md`/ADR;
change `add-validate` с delta `validate/spec.md`, `openspec validate --strict` зелёный;
у каждого требования ≥1 сценарий и источник; gate и exit criteria реализации — в `STATE.md`.
