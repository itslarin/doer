# Tasks

## 1. Документы и контракты
- [x] 1.1 `ADR-0034`; change `use-system-run-time`: proposal, дельта `strategy`
  (`MODIFIED` `REQ-STRATEGY-008`/`REQ-STRATEGY-009`), `design.md`, `tasks.md`;
  `openspec validate use-system-run-time --strict` зелёный

## 2. CLI и тесты
- [x] 2.1 `ArchiveRunCli`: удалить `--generated-at` (передача — явная ошибка);
  системное `Instant.now().truncatedTo(SECONDS)` один раз на прогон для
  `retrievedAt`, `generated_at`, имени версии `--runs-dir`
- [x] 2.2 `ArchiveRunCliTest`: системное время в окне запуска, детерминизм
  отчётов без учёта `generated_at`, уникальные версии `--runs-dir` с
  датой/временем, отказ `--generated-at`

## 3. Документы, проверки и закрытие
- [x] 3.1 Убрать `--generated-at` из `data/runs/README.md` и
  `data/archive/README.md`; обновить `STATE.md`/`04-capability-map.md`, сессию 43
- [x] 3.2 `mvn verify` и `openspec validate --specs --strict` зелёные;
  синхронизировать основную `strategy`; архивировать change; коммит
