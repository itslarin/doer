# Tasks

База путей: `src/main/kotlin/com/example/doer/`. Gate 1: спека `validate`
(`REQ-VALIDATE-008…011`, дельта этого change) — `L3-implementable`; блокирующих `Q`
нет (`Q-0047` — deferred, не блокирует). Решения — `design.md`, `ADR-0040`.
Денежные capability, `GateM1`, `PolicyCertificate`, `RunValidation`,
`ArchiveRunCli`, `pom.xml` не меняются.

## 1. Контракты, модели и append-only реестр

- [x] 1.1 `openspec/changes/add-hypothesis-evaluation/design/hypothesis-protocol.schema.json`
  и `hypothesis-evaluation.schema.json`: JSON Schema draft 2020-12 для
  `hypothesis-protocol-v1`/`hypothesis-evaluation-v1` (поля из design.md, решения
  enum, `gate_m1_evidence: const false`). Проверка: тест валидации эталонных
  примеров и негативных случаев (пересечение OOS, пустой OOS, `family_size` меньше
  числа протоколов, неполный протокол).
- [x] 1.2 `validate/hypothesis/domain/HypothesisModels.kt`: неизменяемые типы
  `HypothesisProtocol`, `HypothesisVersion`, `HypothesisFamily`, `OosSplit`,
  `DatasetSelector`, `DecisionRule`, `Decision`, `HypothesisEvaluation`,
  `FamilyCorrection`, `EvaluationMetrics`; инварианты (непустые OOS/IN, отсутствие
  пересечения, `alpha ∈ (0,1)`, `family_size ≥ 1`, пороги ≥ 0). Проверка:
  unit-тесты инвариантов и граничных значений.
- [x] 1.3 `validate/hypothesis/domain/HypothesisRegistryValidator.kt`: проверка
  семейства (уникальность `(id, version)`, `family_size` ≥ числа протоколов,
  неизменяемость — новая версия после результата даёт новое семейство, результат
  ссылается на существующий протокол). Проверка: unit-тесты на валидный реестр и
  каждое нарушение.
- [x] 1.4 `validate/hypothesis/adapter/outbound/json/HypothesisJson.kt` и
  `FileHypothesisRegistry.kt`: детерминированная сериализация/десериализация,
  чтение/запись
  `data/hypotheses/<family-id>/<hypothesis-id>/protocol-v<N>.json` и
  `eval-<run-id>.json`, отказ при коллизии/перезаписи, append-only. Проверка:
  round-trip тест, тест «повторная запись того же файла — ошибка», тест
  детерминированного вывода при одинаковых входах; временный каталог в тестах.
- [x] 1.5 Зафиксировать решения в `docs/adr/ADR-0040-hypothesis-evaluation.md`
  (статус `accepted`, `L3-implementable`, строки «Где обеспечено» с путями
  change/spec/design), обновить `docs/STATE.md`, `docs/04-capability-map.md`,
  `docs/questions.md` (`Q-0047` deferred). Проверка: файлы существуют, ссылки на
  `REQ-VALIDATE-008…011`/`ADR-0040` разрешаются; `openspec validate
  add-hypothesis-evaluation --strict` зелёный.

## 2. Домен оценки гипотезы

- [x] 2.1 `validate/hypothesis/domain/EvaluateHypothesis.kt`: разбиение наблюдений
  на `in_sample`/`out_of_sample` по селектору протокола, отказ при пересечении или
  пустом OOS, расчёт метрик по split (ROI net, CLV Shin/proportional с проверкой
  знака, покрытие, n ставок/событий), `ClusterBootstrap` по `event_id` с seed
  протокола, калибровка при наличии `strategy_probability`, компаратор тем же
  расчётом. Проверка: unit-тесты на фикстурах (OOS-решение только по OOS,
  пересечение → отказ, пустой OOS → `INSUFFICIENT_DATA`, знак CLV, воспроизводимость
  bootstrap с тем же seed).
- [x] 2.2 `validate/hypothesis/domain/FamilyCorrection.kt`: Holm-Bonferroni по
  `family_size`; отсутствующие в реестре гипотезы семейства учитываются как `p=1`;
  сырое и скорректированное p-значения, список учтённых результатов. Проверка:
  unit-тесты (полное семейство, неполное семейство, `family_size=1`, случай
  «сырое значимо — скорректированное нет»); согласованность с `Strata.holmBonferroni`
  на общем наборе p-значений.
- [x] 2.3 `validate/hypothesis/domain/HypothesisDecision.kt`: правило
  `INSUFFICIENT_DATA` / `CONTINUE_RESEARCH` / `REJECT_CANDIDATE` по
  `decision_rule` протокола и скорректированному p-значению, причины с числами,
  `gate_m1_evidence=false`, отсутствие `PolicyCertificate`. Проверка: unit-тесты
  всех ветвей решения и порогов достаточности.
- [x] 2.4 `validate/hypothesis/application/EvaluateHypothesisUseCase.kt`: сборка
  `HypothesisEvaluation` из протокола, наблюдений, метрик, поправки и решения;
  запись в реестр только при валидном протоколе и валидном отчёте. Проверка:
  unit-тест полного сценария на временном реестре; повторный запуск с тем же
  seed/входом даёт тот же JSON.

## 3. Источник наблюдений, CLI и документация использования

- [x] 3.1 `validate/hypothesis/application/ObservationSource.kt` +
  `validate/hypothesis/adapter/inbound/replay/ReplayObservationSource.kt`: порт и
  первый адаптер из существующего `ReplayRunSource`/`ReplayReport` по
  `dataset`/`split` протокола; ставки → `Observation` (`event_id` = fixture,
  `accepted` по исходу, odds/pnl/won, CLV при наличии эталона Pinnacle).
  Проверка: unit/IT-тест на фикстуре сезонов: наблюдения in/out не пересекаются,
  число ставок совпадает с `ReplayReport`, `RunValidation`/`ReplayRunner` не
  изменены.
- [x] 3.2 `validate/hypothesis/HypothesisCli.kt`: подкоманды `register`
  (валидирует протокол и пишет `protocol-v<N>.json`), `evaluate` (требует
  существующий протокол, пишет `eval-*.json`/`--out-dir`, отказывает без
  протокола), `list` (семейства/протоколы/решения). Проверка: тесты CLI на
  временном каталоге; `evaluate` без `register` возвращает ненулевой код и не
  создаёт файл; повторный `evaluate` с тем же seed воспроизводим.
- [x] 3.3 Обновить `docs/STATE.md` (сессия 52/53: `add-hypothesis-evaluation` —
  активный change, Gate 1 `CAP-VALIDATE` расширен, что дальше), `docs/05-nfr.md`
  (ссылка на воспроизводимость/пометку «не доказательство» для исследовательского
  слоя, если требуется), `docs/04-capability-map.md` (новый слой в
  `CAP-VALIDATE`), при необходимости README/usage в `docs/research/`. Проверка:
  пути и ID разрешаются, документы согласованы с фактическим кодом.

## 4. Интеграционные проверки

- [x] 4.1 `mvn verify` — все unit/IT зелёные, включая новые тесты
  `validate/hypothesis`; старые 274 unit + 15 IT без регрессий.
- [x] 4.2 `openspec validate add-hypothesis-evaluation --strict` и
  `openspec validate --specs --strict` зелёные; дельта `validate/spec.md`
  содержит `REQ-VALIDATE-008…011`, каждое требование имеет сценарий и источник.
- [x] 4.3 Сверка «документ ↔ репозиторий» перед коммитом: пути из `ADR-0040` и
  `STATE.md` существуют; `git status`/`git diff` показывают только ожидаемые
  артефакты; `data/hypotheses/` не содержит сырых данных. После ревью —
  архивирование change и сессионный коммит (`spec:`/`docs:`/`feat:` по
  соглашению репозитория).
