# Tasks

База путей: `src/main/kotlin/com/example/doer/`. Gate 1 `CAP-VALIDATE` пройден
(спека `validate` L3-implementable, блокирующих `Q` нет); задачи ниже — следующий
срез реализации. Ссылки на решения — `ADR-0024`, `docs/STATE.md`.

## 1. Контракт отчёта и временная база

- [x] 1.1 `validate/domain/ValidationModels.kt`: типы `ValidationReport`, `Stratum`,
  `MetricSummary`, `CalibrationEntry`, `ClvEntry`, `RoiEntry`, `CoverageEntry`,
  `SensitivityReport`, `SizingMetrics`, `StressEntry`, `RefusalReason`,
  `PolicyCertificate`, `ValidationDecision` (immutable, без Spring). Проверка:
  компиляция + unit-тест инвариантов (непустые обязательные поля, `BigDecimal`-строки).
- [x] 1.2 `validate/adapter/outbound/json/ValidationReportJson.kt`: детерминированная
  сериализация в контракт `design/validate-report.schema.json` (порядок строк,
  `schema_version=validate-report-v1`, `seed`, `Europe/London`). Проверка: тест
  round-trip и сверка обязательных полей JSON со схемой; `openspec validate` не требуется.
- [x] 1.3 `feed`: добавить признак `kickoff_time_missing` в `ParsedRow`/`ResolvedFixture`
  и пробросить в отчёт (`input.missing_time_fixtures`); пустое `Time` = 23:59
  `Europe/London`, DST через `ZonedDateTime`. Проверка: `CsvFeedAdapterTest` —
  пустое время, летняя/зимняя дата, дата не переносится.
- [x] 1.4 `CsvFeedAdapter`/`BuildCoverageReport`: `clvEligible` только для рынка с
  полным набором Pinnacle closing (не на все котировки матча); OU_2_5 без Pinnacle
  остаётся вне CLV. Проверка: тест `clvEligible` по `(fixture, market)` и покрытие
  по рынку.

## 2. Снятие маржи и CLV — REQ-VALIDATE-001

- [x] 2.1 `validate/domain/MarginRemoval.kt`: proportional (`q_i / Σq`) и Shin
  (`p_i(z)=(sqrt(z²+4(1−z)q_i²/S)−z)/(2(1−z))`, `z` из `Σp_i=1`, бисекция до `1e-12`,
  отказ при невалидном корне/неполном наборе исходов). Проверка: unit-тесты на
  известных векторах, `Σp=1`, неполный набор → нет эталона.
- [x] 2.2 `validate/domain/ClvCalculator.kt`: `clv = odds_taken × p_fair − 1`,
  среднее равновесное по ставкам, отдельно Shin и proportional; отсутствие эталона
  не даёт `0`. Проверка: unit-тесты ставки с эталоном, без эталона, расхождение
  знака методов → отказ вывода.

## 3. Статистика и калибровка — REQ-VALIDATE-002

- [x] 3.1 `validate/domain/ClusterBootstrap.kt`: ресэмплинг по `fixtureId` (все ставки
  события вместе), фиксированное зерно, 95%-й перцентильный CI, детерминизм при
  одинаковых входе и seed. Проверка: тест кластеризации и воспроизводимости.
- [x] 3.2 `validate/domain/Strata.kt`: группировка рынок×лига; пул только
  `reference_only=true`; Holm-Bonferroni по числу страт. Проверка: тест «пул не
  обосновывает допуск», поправка меняет значимость при K>1.
- [x] 3.3 `validate/domain/Calibration.kt`: log-loss стратегии против baseline
  закрытия Pinnacle (Shin) на покрытом подмножестве; при отсутствии Pinnacle —
  пометка «недоступна», без подмены; провал — ранний стоп. Проверка: тесты
  улучшенной/ухудшенной калибровки и порядка разделов отчёта.

## 4. Чувствительность и время — REQ-VALIDATE-004, 005

- [x] 4.1 `validate/application/RunSensitivity.kt`: отдельные replay-прогоны из
  сохранённого сырья по lookback `24/48/72/120` (базово 72) и offset
  `24/48/72/120` (базово 48), при базовом значении другого параметра; флаги
  `baseline`/`conservative`, `LEAK_SUSPECTED` по правилам `ADR-0024`. Проверка:
  тест на малой фикстуре — 4 значения каждой сетки, детекция утечки, базовые флаги.
- [x] 4.2 `InMemoryFeedStore`/`HistoryPort`: результат не виден до
  `kickoff + settlement_offset`; проверить `PENDING` до срока и чувствительность
  offset. Проверка: тест PIT для результата и таблицы offset.
- [x] 4.3 Чувствительность по матчам с `kickoff_time_missing`: счётчик в отчёте и
  прогон без них; различие знака → `LEAK_SUSPECTED`. Проверка: тест с пустым `Time`.

## 5. Покрытие и отчёт — REQ-VALIDATE-006, 007

- [x] 5.1 `validate/application/ValidationReportBuilder.kt`: сборка отчёта из replay,
  CLV, ROI, покрытия `BuildCoverageReport` по сезону и рынку; исключённые из CLV
  остаются в ROI; сезон 25/26 с неполным покрытием помечается ограниченным и не
  может быть единственным основанием. Проверка: тест на фикстуре с матчем без
  Pinnacle и на двух сезонах.
- [x] 5.2 `validate/application/RunValidation.kt`: оркестрация (replay → метрики →
  чувствительность → отчёт); прогон с `producesEvidence=false` даёт `notice` «не
  доказательство» и запрет сертификата. Проверка: `ValidateModuleTest` и сквозной
  тест на фикстуре.

## 6. Gate M1, сертификат и отказ — REQ-VALIDATE-003

- [x] 6.1 `validate/domain/GateM1.kt`: OOS-проверка, `CLV > 0` на 95%-м CI под
  обоими методами после Holm, `ROI ≥ 2% net` на полной выборке; отказы с кодами
  (`CALIBRATION_FAILED`, `CLV_NOT_SIGNIFICANT`, `ROI_BELOW_THRESHOLD`,
  `CLV_POSITIVE_ROI_NONPOSITIVE`, `IN_SAMPLE_ONLY`, `LEAK_SUSPECTED`, `NOT_EVIDENCE`)
  и числами. Проверка: unit-тесты каждого сценария `REQ-VALIDATE-003`.
- [x] 6.2 `PolicyCertificate` привязан к тройке (политика, конституция, банкролл)
  счёта; смена любого элемента/чужой счёт → недействителен; отказ не создаёт
  сертификат. Проверка: тест инвалидации и отказа без побочных эффектов.
- [x] 6.3 Пороговые значения (`P(ruin)`, `drawdown`, `CVaR`) берутся из конституции
  счёта (`Q-0014`), не из кода/спеки; в бумажном режиме допуск не требуется.
  Проверка: тест смены порога конституции меняет вердикт без правки кода.

## 7. Сайзинг и стресс — REQ-VALIDATE-007

- [x] 7.1 `validate/domain/SizingStress.kt`: Monte Carlo / block-bootstrap по
  событиям, `P(ruin)`, `P(просадка > X)`, `max_required_stake`, `CVaR`; стресс
  ROI=0 и ROI=−2%; пороги из конституции. Проверка: детерминированные тесты с
  seed, проверка метрик и отказа при превышении порога.
- [x] 7.2 Включить сайзинг/стресс в отчёт и `GateM1`; проверить, что отчёт содержит
  оба сценария и раздел `sizing`. Проверка: тест отчёта и отказа `STRESS_FAILED`.

## 8. Закрытие среза

- [x] 8.1 `mvn test` и `mvn verify` зелёные (включая `ReplaySmokeIT`,
  `ValidateModuleTest`); новые тесты покрывают все сценарии `REQ-VALIDATE-001..007`.
- [x] 8.2 Документы выровнены: `docs/STATE.md`, `docs/adr/ADR-0024-*.md`,
  `docs/questions.md`, запись сессии; `openspec validate add-validate --strict`
  зелёный.
