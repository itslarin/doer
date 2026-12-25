# remove-account-opening-barriers

## Why
Ответ на `Q-0038`: количественных ограничений на открытие нового счёта нет — счета
могут открываться разными пользователями (владелец может не совпадать с инициатором,
`ADR-0022`). Барьеры `ADR-0023` (лимит/частота/интервал, задержка после останова,
минимальный стартовый капитал) отменяются (`ADR-0026`). `R-12` принимается как
осознанный риск: останов/исчерпание одного счёта не ограничивает открытие нового.

## What changes
- `REQ-CONTROL-005`: убираются количественные барьеры и холодная конфигурация
  параметров; остаются право `ACCOUNT_OPEN`, холодная операция и отказ без права до
  genesis. Незаданных параметров и fail-closed по ним больше нет.
- `REQ-CONTROL-006`: журнал открытий сохраняется (append-only, отдельно от касаний),
  но без снимка версии и значений параметров барьеров; ссылка на остановленный/
  исчерпанный счёт того же владельца/инициатора сохраняется для аудита.
- `REQ-REPORT-004`: строка открытия в отчёте — без снимка параметров барьеров.
- Код/схема: удаляются `OpeningBarrierParams`/`BarrierConfig`/`BarrierProfile`,
  `opening_barrier_config`, колонки параметров в `account_opening`, проверки барьеров
  и коды отказов барьеров; чистая проверка сводится к праву `ACCOUNT_OPEN`.
- `ADR-0023` частично заменён `ADR-0026`; `Q-0038` закрыт; `R-12` — принятый риск.

## Impact
- Спецификации: `openspec/specs/control/spec.md` (`REQ-CONTROL-005`, `REQ-CONTROL-006`),
  `openspec/specs/report/spec.md` (`REQ-REPORT-004`).
- Документы: `ADR-0026`, `ADR-0023`, `ADR-0018`, `01-scope.md` (`R-12`), `02-glossary.md`,
  `03-domain-model.md`, `04-capability-map.md`, `05-nfr.md`, `journeys/J-06`, `questions.md`,
  `STATE.md`.
- Код: `control` (`ControlModels`, `ControlPorts`, `ControlService`, `JdbcControlStore`,
  `AccountOpeningRules`), `report` (`AccountReport`, `BuildAccountReport`), схема
  `control/2026-12-25-control.sql`, тесты `control`/`report`.
- Не входит: право `ACCOUNT_OPEN`, холодная операция и журнал открытий остаются
  (`ADR-0018`, `ADR-0019`, `ADR-0022`, `ADR-0023`); внешние счета на третьих лиц —
  non-goal (`01-scope.md`, `AGENTS.md`).
