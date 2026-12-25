# Tasks

## Документы
- [x] 1.1 `ADR-0026` — отмена количественных барьеров, `R-12` принятый риск, `Q-0038` закрыт
- [x] 1.2 `ADR-0023`/`ADR-0018` — пометить частичную замену/изменение, снять `Q-0038` из open_questions
- [x] 1.3 `01-scope`, `02-glossary`, `03-domain-model`, `04-capability-map`, `05-nfr`,
  `journeys/J-06`, `questions.md` — синхронизировать с `ADR-0026`

## Спецификации
- [x] 2.1 `control`: `REQ-CONTROL-005` — только право `ACCOUNT_OPEN` и холодная операция,
  без количественных барьеров и fail-closed по незаданным параметрам
- [x] 2.2 `control`: `REQ-CONTROL-006` — журнал без снимка параметров барьеров, ссылка
  на остановленный/исчерпанный счёт сохраняется
- [x] 2.3 `report`: `REQ-REPORT-004` — строка открытия без снимка параметров

## Код и схема
- [x] 3.1 `control`: удалить `BarrierProfile`/`OpeningBarrierParams`/`BarrierConfig`,
  коды отказов барьеров, `configureBarriers`; `AccountOpeningRules` вместо `OpeningBarriers`
- [x] 3.2 `control`: `ControlStore`/`JdbcControlStore`/`InMemoryControlStore` без
  конфигурации барьеров и `lockUser`/`openingsByActor`; `ControlService.openAccount` без проверки барьеров
- [x] 3.3 схема `control/2026-12-25-control.sql`: удалить `opening_barrier_config` и
  колонки параметров из `account_opening`
- [x] 3.4 `report`: `AccountOpeningReportRow`/`BuildAccountReport` без снимка параметров
- [x] 3.5 тесты: `AccountOpeningRulesTest`, `ControlServiceTest`, `ControlServiceIT`,
  `AccountReportTest` — отказ без права, многократное открытие и после останова (R-12), журнал/отчёт

## Проверки
- [x] 4.1 `mvn verify` зелёный (unit + Testcontainers IT)
- [x] 4.2 `openspec validate remove-account-opening-barriers --strict` и `--specs --strict` зелёные
- [x] 4.3 архивация change, сессия, `STATE.md`, коммит
