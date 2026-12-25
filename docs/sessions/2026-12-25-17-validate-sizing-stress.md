---
id: SESSION-2026-12-25-17
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, add-validate, REQ-VALIDATE-007, ADR-0024, Q-0014, sessions/2026-12-25-16-validate-report-gate]
---

# 2026-12-25 · 17 — срез 4 `add-validate`: сайзинг/стресс и закрытие среза

**Цель сессии:** задачи 7.1–7.2 `add-validate` — `SizingStress`, включение в отчёт и
`GateM1`; закрытие 8.1–8.2.
**Exit:** все 21 задача `tasks.md` отмечены, `mvn test`/`mvn verify` зелёные (включая
`ReplaySmokeIT`, `ValidateModuleTest`), тесты покрывают `REQ-VALIDATE-001..007`,
`openspec validate add-validate --strict` зелёный, документы/сессия обновлены, коммит.

## Решили

- **`SizingStress.kt` (задача 7.1, `validate/domain/SizingStress.kt`).**
  Monte Carlo / кластерный bootstrap по событиям `fixtureId`: события
  пересэмплируются с возвращением целиком, все ставки события входят в реплику вместе,
  число событий в реплике равно числу событий истории. В каждом пути счёта
  `StakingPort` предлагает ставку от доступного банкролла, `RiskPort` применяет
  конституцию (отказ — ставка пропускается), исход меняет банкролл. Метрики:
  `P(ruin)` (банкролл ≤ 0 или политика не может предложить положительную ставку),
  `P(drawdown > X)` (максимальная просадка от пика выше порога X),
  `max_required_stake`, `CVaR` (средний терминальный возврат худших 5% путей).
  Сценарии ROI=0 и ROI=−2% — сдвиг прибыли каждой ставки на
  `(наблюдаемый_ROI − r) × ставка`: край обнуляется/становится отрицательным,
  разброс исходов сохраняется. Оба сценария считаются на одних и тех же репликах;
  `Random(seed)` и сортировка событий дают детерминизм. Пустая история даёт нулевые
  метрики без ложного отказа.
- **Порог просадки (Q-0014).** `SizingStress` требует `drawdownThreshold` явно, без
  константы в коде. `RunValidation` берёт `ConstitutionThresholds.drawdownThreshold`,
  если пороги конституции заданы; в paper (`thresholds = null`) использует отчётный
  `paperDrawdownThreshold` (по умолчанию 1.0 — полная потеря, не лимит допуска).
- **Включение в отчёт и `GateM1` (задача 7.2).** `ValidationRunRequest` больше не
  принимает `sizing`/`stress` снаружи: `RunValidation` считает их по расчётным ставкам
  базового replay (VOID/PENDING исключены) тем же `StakingPort`/`RiskPort`; seed —
  `configuration.bootstrapSeed`, число реплик — `sizingSimulations` (по умолчанию
  1000). Отчёт содержит раздел `sizing` и оба `stress`-сценария; `GateM1` уже
  проверял пороги (`SIZING_THRESHOLD_EXCEEDED`/`STRESS_FAILED`) — теперь получает
  вычисленные метрики и отказывает с числами. Контракт JSON не менялся.
- **Тесты.** Новый `validate/domain/SizingStressTest.kt` (4): детерминизм при одном
  seed, оба сценария на общих репликах, `ROI_MINUS_2.cvar < ROI_0.cvar`, исчерпание
  all-in и превышение просадки, пустая история. `RunValidationTest` расширен:
  отчёт содержит `sizing`/оба `stress`-сценария с вычисленными метриками; порог
  конституции по `P(ruin)` даёт отказ `SIZING_THRESHOLD_EXCEEDED` с числом.
  `GateM1Test` (13, включая `STRESS_FAILED`) без изменений.
- **Документы.** `tasks.md` — отмечены 7.1–7.2, 8.1–8.2 (21/21); `STATE.md` выровнен
  (срез `CAP-VALIDATE` реализован, готов к архивации); `ADR-0024` обновлён раздел
  «Где реализовано/обеспечено»; `questions.md` — новых `Q` нет.

## Отложили

- Архивацию change `add-validate` (sync `openspec/specs/validate/spec.md`) — следующая
  сессия.
- Хвост `add-accounts` (7 задач `CAP-CONTROL`), Gate 1 `CAP-LEDGER`/`CAP-EXEC` (блокирует
  `Q-0039`), live/M1; `Q-0014`, `Q-0038`, `Q-0039` остаются открытыми, текущий срез не
  блокируют. Новых `Q` и `ADR` нет.

## Следующий шаг

Сессия 18: архивировать `add-validate` и выбрать следующий срез (`CAP-CONTROL` либо
снятие `Q-0039`/`Q-0022` для `CAP-LEDGER`/`CAP-EXEC`).

## Проверки

`mvn verify` — BUILD SUCCESS: 129 unit-тестов (0 failures, 0 errors; включая
Testcontainers Postgres, `ModularityTest`, `FeedModuleTest`, `ValidateModuleTest`),
`ReplaySmokeIT` 1/1. `openspec validate add-validate --strict` — зелёный. Ветка `main`.
