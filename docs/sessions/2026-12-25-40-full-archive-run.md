---
id: SESSION-2026-12-25-40
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, ADR-0031, ADR-0030, ADR-0024, REQ-STRATEGY-006, REQ-STRATEGY-008, J-07, sessions/2026-12-25-38-implement-add-strategy, sessions/2026-12-25-39-archive-add-strategy]
---

# 2026-12-25 · 40 — пакетный архивный прогон и полный архив

**Цель сессии:** реализовать пакетный архивный прогон (`--seasons`, полные
артефакты `validate-report-v1`/`coverage-report-v1`, индексация без изменения
PIT-семантики) и выполнить его на полном архиве 70 CSV.
**Exit:** change `refine-archive-run` архивирован; `mvn verify` и
`openspec validate --specs --strict` зелёные; `ADR-0031`, `STATE.md`,
`04-capability-map.md`, сессия и коммит обновлены; результаты полного прогона
зафиксированы.

## Решили

- **Change `refine-archive-run` и `ADR-0031`.** Новая дельта `strategy` —
  `REQ-STRATEGY-008` «Операционный прогон архива»: пакетный прогон нескольких
  сезонов, артефакты `replay-summary.json`, `validation-report.json`
  (`validate-report-v1`), `coverage-report.json` (`coverage-report-v1`), сырьё в
  `source/`, детерминизм, сохранение PIT-семантики. Контракт покрытия —
  `design/coverage-report.schema.json` (`coverage-report-v1`); `ADR-0031`
  фиксирует раскладку `<archive-dir>/<season>/<file>.csv`, семантику `--season`
  (плоский legacy-режим) и `--seasons`, а также границы in-memory paper-прогона.
- **Реализация.**
  - `feed/CoverageReportJson.kt` — детерминированный JSON отчёта покрытия
    (decimal-строки, каноническая сортировка массивов).
  - `validate/ArchiveRunCli.kt` — `--seasons` (подкаталоги сезонов), прежний
    `--season`, `league` опционален, URL `archive://<season>/<file>`, снятие
    UTF-8 BOM у `strategy-config-v1`, запись `replay-summary.json`
    (+`seasons`), `validation-report.json`, `coverage-report.json`, `source/`.
  - `validate/ArchiveRunner.kt` — базовый replay агрегирует все уникальные
    сезоны запроса тем же объединением, что `RunValidation` (ставки с
    атрибуцией `season`/`league`, turnover/P&L/ROI/CLV skeleton).
  - `feed/ArchiveFeatureSource.kt` — хронологический индекс завершённых матчей
    и скользящее состояние Elo/формы/отдыха по горизонту `asOf` со сбросом при
    обратном ходе; семантика PIT сохранена.
  - `feed/adapter/outbound/csv/InMemoryFeedStore.kt` — кэш активного набора и индексы
    по `FixtureId`/сезону (инвалидация при `save`).
  - `catalog/CatalogRegistry.kt` (`findEvent`) + `CatalogService.kt` — точный
    поиск события по ключу вместо полного списка на каждую строку.
  - `ledger/InMemoryLedger.kt` — кэш `LedgerState` на счёт со сбросом при
    `append`.
- **Тесты.** `ArchiveRunCliTest` (пакетный прогон двух сезонов, BOM, три
  артефакта, декодирование `ValidationReport`, покрытие, `source/raw`),
  `CoverageReportJsonTest` (детерминизм, сортировка, соответствие схеме),
  `ArchiveFeatureSourceTest` (+ сравнение скользящего состояния со свежим
  пересчётом при прямом/обратном порядке запросов). `mvn verify` — 262 unit +
  15 IT, 0 failures/errors.
- **Полный архив (внешние данные, в репозиторий не добавлены).** Скачаны 70 CSV
  football-data.co.uk (10 лиг × сезоны `1920…2526`) в temp-каталог
  `C:\Users\Alex\AppData\Local\Temp\opencode\doer-archive` (13 261 070 байт).
  Запуск:
  `ArchiveRunCli --seasons 1920,2021,2122,2223,2324,2425,2526 --replicates 1000`
  с явным `strategy-config-v1` (`quote_bookmaker=MARKET_AVG`, `min_edge=0.05`,
  Elo 1500/K20/home60, форма 5/0.3, отдых 7/0.1, ничья 0.25, версия
  `v-archive-2026-12-25`), `lookback=72`, `offset=48`, банкролл 300 000,
  `staking_fraction=0.015`, `seed=0`. Артефакты — в
  `C:\Users\Alex\AppData\Local\Temp\opencode\doer-archive-run`.
  - Загружено 27 972 матча, 25 строк в карантине; 269 команд; seeded/loaded
    совпали.
  - Базовая ставка: 21 876 ставок (все рассчитаны), turnover
    `17 778 715.86`, P&L `−1 960 647.5134` paper-единиц.
  - `ValidationReport`: `decision.status=REFUSED`, причина —
    `CALIBRATION_FAILED` по всем 10 стратам X1X2 (log-loss стратегии хуже
    рыночного baseline), CLV Shin отрицательный по всем стратам
    (−0.067…−0.096), ROI по всем стратам отрицательный; `LEAK_SUSPECTED` в
    чувствительности lookback (включая 120 ч); sizing/stress: `prob_ruin=1.0`
    на истории (отрицательный край при 1.5% банкролла), stress ROI=0
    `prob_ruin=0.066`, ROI=−2% `0.562`.
  - Покрытие: 350 строк; CLV-пригодность X1X2 по сезонам 99.8–100%, сезон 25/26 —
    44.7% (Pinnacle closing ограничен, как в `RES-01`).
  - Время прогона — около 142 с (1000 bootstrap-реплик) на JDK 25; результат
    детерминирован (одни и те же входы/seed).
  - Вывод: baseline-модель без края (ожидаемо для первого прогона; это не
    доказательство прибыли), контур прогона работает на полном архиве.
- **Документы.** `ADR-0031`; `openspec/specs/strategy/spec.md` дополнена
  `REQ-STRATEGY-008`; `04-capability-map.md` — срез `refine-archive-run`
  архивирован, исправлена устаревшая строка про `strategy`-заглушку; `STATE.md` —
  фаза, зрелость, ADR-0031, закрытие `refine-archive-run`, сессия 40; change
  перенесён в `openspec/changes/archive/2026-12-25-refine-archive-run/`
  (`--skip-specs`, основная спека уже синхронизирована).

## Отложили

- **Gate M1 не пройден:** полный прогон baseline отказан (`CALIBRATION_FAILED`,
  отрицательные CLV/ROI); реальные деньги недоступны (`ADR-0013`). Параметры
  `Q-0043` остаются deferred; использованный конфиг — явный exploratory-выбор
  сессии 40, не значения по умолчанию и не сертификат.
- Полные CSV не коммитятся в репозиторий (внешние данные); артефакты прогона —
  в temp-каталоге.
- `CAP-INTAKE` (`Q-0007`/`Q-0019`/`Q-0004`), `CAP-DETECT` (MVP-2), полная
  `CAP-STRATEGY` с intake, `Q-0024`/`Q-0005`/`Q-0008` — вне среза.
- Следующий срез и Gate 1 — сессия 41.

## Следующий шаг

Сессия 41: выбрать следующий срез/шаг и зафиксировать Gate 1/exit criteria в
`STATE.md`: например, итерация baseline/калибровки (явная версия конфига,
`Q-0043`), либо `CAP-INTAKE` после снятия блокирующих `Q`, либо `CAP-DETECT`;
альтернативы — с трейд-оффами. Gate M1 и AL-1 paper не меняются.

## Проверки

- `openspec validate refine-archive-run --strict` — valid (до архивации).
- `openspec validate --specs --strict` — 10 passed, 0 failed; `strategy` —
  `REQ-STRATEGY-008` в основной спеке; активных change нет.
- `mvn verify` — 262 unit + 15 IT, 0 failures/errors (Testcontainers Postgres
  зелёные).
- `design/coverage-report.schema.json` — разобран как JSON; `CoverageReportJsonTest`
  сверяет ключи, порядок и детерминизм.
- `ArchiveRunCliTest` — два сезона (`1819`, `2425`), BOM, одинаковые артефакты
  при повторе, `ValidationReportJson.decode`, coverage и `source/raw` (2 файла).
- Полный прогон: 70 CSV → 27 972 загруженных матчей, 21 876 ставок,
  `validation_status=REFUSED`, ~142 с; CSV и артефакты вне репозитория
  (`git status` не содержит данных полного архива).
