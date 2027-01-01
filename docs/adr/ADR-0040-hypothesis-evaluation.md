---
id: ADR-0040
status: accepted
maturity: L3-implementable
updated: 2027-01-01
sources: [ADR-0010, ADR-0012, ADR-0024, ADR-0041, ADR-0042, RES-02]
open_questions: []
---
# ADR-0040: Исследовательский слой проверки гипотез в `CAP-VALIDATE`

## Контекст
Проверка исследовательских гипотез до сих пор жила вне системы: ad-hoc
Python-скрипты (`spikes/line_movement_oos.py`, `RES-02`) не фиксируют
протокол до прогона, не проверяют OOS-разбиение машинно, не корректируют
значимость на число проверенных гипотез и не сохраняют отрицательные результаты
в репозитории. В `CAP-VALIDATE` есть `ClvCalculator`, `Strata` (Holm по стратам
рынок × лига), `ClusterBootstrap`, `Calibration` и `GateM1`, но
`ValidationSample` — ручной флаг запроса, а реестра гипотез и семейной поправки
нет (`REQ-VALIDATE-008…011`).

Границы: денежные capability, `GateM1`, `PolicyCertificate`, `RunValidation`,
`ArchiveRunCli`, `ReplayRunner` и `pom.xml` не меняются; live-адаптеров на момент решения нет
(позднее разрешены `ADR-0049`); режим AL-1 paper. Этот слой — исследовательский: его результат не
является доказательством Gate M1 и не выдаёт `PolicyCertificate`.

## Решение
1. **Пакет и границы.** Новый пакет `validate/hypothesis` рядом с
   `validate/domain` и `validate/application`: домен
   (`validate/internal/hypothesis/domain`), приложение
   (`validate/internal/hypothesis/application`), JSON-адаптер
   (`validate/internal/hypothesis/adapter/outbound/json`), первый адаптер источника
   (`validate/soccer`) и `HypothesisCli`. Домен без Spring
   и БД; новых внешних зависимостей нет.
2. **Протокол `hypothesis-protocol-v1`** (`hypothesis-protocol.schema.json`,
   draft 2020-12, `additionalProperties: false`): `id`, `version`, `family_id`,
   `family_size`, `rule` (описание + параметры), `dataset` (источник, сезоны,
   турниры, лига, `extra`), `split` (`dimension`: `season`/`tournament`,
   непустые непересекающиеся `in_sample`/`out_of_sample`), `comparator`,
   `primary_metric` (`CLV_SHIN`/`ROI_NET`), `decision_rule` (`alpha`,
   `min_oos_events`, `min_oos_bets`, `min_clv_coverage`), `metric_definition`
   (для CLV обязательны эталон и направление), `seed`, `sources`.
   Изменение любого поля после результата — новая `version` и новый `family_id`
   (проверяется валидатором реестра); в отчёт пишется `protocol_hash` — sha256
   канонического JSON протокола.
3. **Append-only реестр в репозитории.** Файлы
   `data/hypotheses/<family-id>/<hypothesis-id>/protocol-v<N>.json` и
   `eval-<UTC timestamp>-<12 символов protocol_hash>.json`. Запись только
   `CREATE_NEW`: существующий файл не перезаписывается (коллизия — ошибка).
   `HypothesisRegistryValidator` проверяет уникальность `(id, version)`, единый и
   не меньший числа протоколов `family_size`, одну версию гипотезы на семейство,
   ссылку результата на существующий протокол, совпадение семейства/размера и
   (в файловом реестре) `protocol_hash` отчёта с зарегистрированным протоколом.
4. **Наблюдения и источник.** `Observation` фиксирует `event_id` (кластер
   bootstrap), `season`/`tournament`, `market`, `league`, `selection`,
   `accepted`, `settled`, `odds`, `stake`, `pnl`, `won`, `marketOutcome`
   (нужен для однозначного исхода калибровки на 1X2), `closingOdds` (полный
   набор котировок рынка), `strategyProbability`. Порт `ObservationSource`
   отдаёт `ObservationBatch` (наблюдения, опциональный компаратор, версию
   источника). Первый адаптер `ReplayObservationSource` строит наблюдения из
   существующего `ReplayRunSource`/`ReplayReport` по сезонам протокола, ставки →
   `Observation` (`event_id = fixtureId`, фильтр лиги/турниров, CLV при наличии
   закрывающего рынка Pinnacle). Компаратор этим адаптером не строится;
   тиковый адаптер из `data/archive-movement/` — отдельный ADR по `Q-0045`,
   без изменения домена оценки.
5. **OOS-разбиение и метрики.** `EvaluateHypothesis.partition` раскладывает
   наблюдения по `season` или `tournament`; пересечение события между
   `in_sample` и `out_of_sample` — ошибка; метки вне обоих списков в выборку не
   входят. Метрики по каждому split считаются раздельно: ROI net, оборот, P&L,
   покрытие CLV, CLV Shin и proportional (`ClvCalculator`), кластерный bootstrap
   по `event_id` с `seed` протокола (`ClusterBootstrap`), калибровка по OOS при
   наличии `strategy_probability` (`Calibration`). Компаратор считается тем же
   расчётом на OOS; пустой OOS-компаратор считается отсутствующим. Сырое
   одностороннее p-значение основной метрики — по bootstrap-интервалу той же
   формулой, что в `GateM1`.
6. **Семейная поправка.** `FamilyCorrectionCalculator` — Holm-Bonferroni по
   зарегистрированному `family_size`, а не по числу найденных результатов:
   гипотезы семейства без результата в реестре участвуют как `p = 1`; для
   зарегистрированных, но ещё не оценённых — `raw_p = null`, `missing = true`.
   Формула согласована с `Strata.holmBonferroni` (проверено тестом на общем
   наборе p-значений). Поправка по стратам (`REQ-VALIDATE-002`) остаётся
   самостоятельной.
7. **Правило решения.** `INSUFFICIENT_DATA` — если OOS пуст/без ставок,
   `n_events < min_oos_events`, `n_bets < min_oos_bets`, покрытие CLV ниже
   `min_clv_coverage` для основной метрики `CLV_SHIN`, недоступен bootstrap
   основной метрики или нет компаратора. Иначе `CONTINUE_RESEARCH` — если
   скорректированное p основной метрики `≤ alpha`, эффект положителен и знак
   CLV Shin/proportional не расходится (при доступных обоих); иначе
   `REJECT_CANDIDATE`. Причины содержат числа; `gate_m1_evidence` всегда
   `false`, `notice` содержит пометку «не доказательство Gate M1:
   `PolicyCertificate` не выдаётся».
8. **Отчёт `hypothesis-evaluation-v1`** (`hypothesis-evaluation.schema.json`,
   draft 2020-12, `gate_m1_evidence: const false`): протокол/хэш, семейство,
   `generated_at`, `source` (`dataset`, `input_hash`, `source_version`), `splits`
   (`in_sample`/`out_of_sample`), компаратор, калибровка (nullable), семейная
   поправка с p-значениями и списком учтённых гипотез, решение, причины,
   пометка. Детерминированная сериализация: порядок полей/массивов и словарей
   канонический, дробные значения — строки `BigDecimal` в plain-нотации, UTC.
   Отрицательные результаты и `INSUFFICIENT_DATA` сохраняются в реестре
   append-only и не удаляются.
9. **CLI `HypothesisCli`.** Подкоманды `register` (`--protocol`, `--registry`),
   `evaluate` (`--hypothesis-id`, опционально `--version`, `--generated-at`,
   `--replicates`, `--out-dir`, `--registry`), `list` (`--registry`). Реестр по
   умолчанию — `data/hypotheses`; `--replicates` по умолчанию 10 000;
   `--generated-at` фиксирует время для воспроизводимого отчёта (по умолчанию —
   текущее UTC с точностью до секунды). `evaluate` отказывает без
   зарегистрированного протокола с ненулевым кодом и не создаёт файл отчёта;
   `list` показывает семейства, протоколы и последнее решение (`НЕ ОЦЕНЁН`,
   если оценки нет).

10. **Повторное использование `data/archive-movement/` для исследовательских
    гипотез.** Новые пре-регистрированные exploratory-гипотезы слоя
    `validate/hypothesis` могут использовать `data/archive-movement/` (срез и/или
    `rest/`) повторно, без требования неиспользованных ранее данных.
    - Пре-регистрация остаётся обязательной: протокол (`hypothesis-protocol-v1`)
      с правилом, параметрами, семейством, `family_size`, OOS-разбиением и
      критерием решения фиксируется до прогона и не меняется после результата
      (`REQ-VALIDATE-008`). Перебор порогов/подгрупп после результата запрещён;
      новая гипотеза — отдельная запись/семейство, а не продолжение `RES-02`.
    - Переиспользование — только exploratory: `gate_m1_evidence=false`,
      `PolicyCertificate` не выдаётся; результат не является доказательством
      Gate M1 и не ослабляет `ADR-0010`/`ADR-0024`. Для Gate M1 по-прежнему нужно
      собственное out-of-sample доказательство края (CLV/ROI) и история счёта;
      независимость данных для Gate M1 не отменяется.
    - Провенанс переиспользования фиксируется в `dataset.extra` протокола
      (например `archive_reuse=true`, `prior_family=res-02-line-movement`,
      `prior_result=REJECT_CANDIDATE`); `sources` ссылается на `ADR-0040`,
      `ADR-0042` и `RES-02`. `family_size` честно отражает заявленное семейство;
      ограничение независимости выборки указывается в описании/`dataset.extra` и
      учитывается при интерпретации.
    - История `RES-02` (вердикт `REJECT_CANDIDATE`, протокол и `eval-*.json`) не
      меняется; поправка в `docs/research/results-ledger.md` действует только для
      будущих гипотез. Схемы `hypothesis-protocol-v1`/`hypothesis-evaluation-v1`,
      `EvaluateHypothesis`, `LineObservationSource`, Gate M1, `PolicyCertificate`,
      денежные capability и live-границы не меняются.
    - Альтернативы: оставить правило новых данных (отклонено — для текущего
      архива блокирует новые гипотезы при отсутствии новых источников); считать
      переиспользование полноценным OOS/Gate M1 (отклонено — выборка уже
      просмотрена, независимость нарушена); разрешить без пре-регистрации
      (отклонено — p-hacking).

## Рассмотренные альтернативы
- **Расширить `ValidationRunRequest` флагами `family_size`/OOS.** Отклонено:
  смешивает допуск счёта (Gate M1) и исследование, ломает `validate-report-v1`
  и инвариант «сертификат только по истории счёта».
- **Хранить протокол/отчёт в YAML или Markdown.** Отклонено: JSON уже
  используется для `validate-report-v1`/`strategy-config-v1`, схема
  проверяется тестом, машинная сверка воспроизводима.
- **Таблица в Postgres.** Отклонено: реестр маленький, должен быть виден в
  diff/ревью без запуска приложения; БД усложняет воспроизводимость и бэкап.
- **Переиспользовать `RunValidation` целиком.** Отклонено: он считает Gate M1,
  сайзинг и стресс, привязан к счёту и не даёт OOS-разбиение по протоколу.
- **Поправка Bonferroni вместо Holm.** Отклонено: консервативнее без выигрыша
  в простоте; Holm уже реализован в `Strata` и переиспользуется по контракту.
- **Решение `ACCEPT`.** Отклонено: допуск — только Gate M1 по счёту;
  исследовательский слой может лишь продолжить или отклонить кандидата.
- **Только библиотека без CLI.** Отклонено: без CLI протокол и результат нельзя
  воспроизвести одной командой из репозитория.

## Риски и компромиссы
- Соблазн подгонки протокола после результата → append-only проверяется тестом
  реестра, `protocol_hash` в отчёте, новая версия после результата обязана быть
  в новом семействе.
- Неполное семейство занижает поправку → отсутствующие гипотезы считаются
  `p = 1`; знаменатель берётся из протокола (`family_size`), а не из числа
  найденных результатов. `Q-0047` закрыт историческим backfill-ом `RES-02`:
  запись явно помечена как перенос, не машинный пересчёт; схема
  и подход не менялись.
- Первый адаптер ограничен replay-отчётом и не строит компаратор → решение без
  компаратора `INSUFFICIENT_DATA`, явно и консервативно; тиковый источник —
  отдельный ADR (`Q-0045`).
- Дублирование логики метрик с `CAP-VALIDATE` → используются те же
  `ClvCalculator`/`ClusterBootstrap`/`Calibration`/Holm-формула; `RunValidation`
  не переписывается.
- Пороги протокола могут быть выбраны произвольно → пороги — явные поля
  протокола с валидацией диапазонов и видны в diff до прогона; методология их
  выбора остаётся за исследователем.

## Где реализовано/обеспечено
- Требования: `openspec/specs/validate/spec.md`
  (`REQ-VALIDATE-008…011`, у каждого требования сценарии и источник).
- Контракты: `openspec/schemas/hypothesis-protocol.schema.json`,
  `openspec/schemas/hypothesis-evaluation.schema.json`.
- Домен и контракт: `src/main/kotlin/com/example/doer/validate/internal/hypothesis/domain/HypothesisModels.kt`
  (протокол, отчёт, наблюдения, инварианты, `gateM1Evidence = false`),
  `HypothesisRegistryValidator.kt`, `EvaluateHypothesis.kt`,
  `FamilyCorrection.kt`, `HypothesisDecision.kt`.
- Приложение и порты: `src/main/kotlin/com/example/doer/validate/internal/hypothesis/application/HypothesisRegistry.kt`,
  `ObservationSource.kt`, `EvaluateHypothesisUseCase.kt`.
- Адаптеры и CLI: `src/main/kotlin/com/example/doer/validate/internal/hypothesis/adapter/outbound/json/HypothesisJson.kt`,
  `FileHypothesisRegistry.kt`,
  `src/main/kotlin/com/example/doer/validate/soccer/internal/application/ReplayObservationSource.kt`,
  `src/main/kotlin/com/example/doer/validate/hypothesis/HypothesisCli.kt`.
- Тесты: `src/test/kotlin/com/example/doer/validate/internal/hypothesis/` и
  `src/test/kotlin/com/example/doer/validate/hypothesis/HypothesisCliTest.kt`
  (11 классов, 71 тест: модели, валидатор реестра, JSON round-trip/детерминизм/схемы,
  файловый append-only реестр, OOS/метрики/bootstrap/калькуляция p, семейная
  поправка и совпадение с `Strata.holmBonferroni`, ветви решения, полный
  сценарий use case, replay-адаптер, CLI, проверка данных `data/hypotheses/`).
  `mvn verify` — 345 unit + 15 IT, 0 failures/errors; точечно:
  `mvn -q test -Dtest="com.example.doer.validate.hypothesis.**,com.example.doer.validate.internal.hypothesis.**"`.
- Реестр и usage: `data/hypotheses/README.md` (append-only, без сырых данных),
  `docs/research/results-ledger.md` (формат, команды CLI, границы).
- Backfill `RES-02` (`Q-0047` закрыт):
  `data/hypotheses/res-02-line-movement/away-open-to-h1-drop-0.03/protocol-v1.json`
  (пре-регистрация `4fbe91d`), `eval-20261226T145814Z-544a589d1006.json`
  (`REJECT_CANDIDATE`, `gate_m1_evidence=false`); provenance — `dataset.extra`
  (`backfill=true`, `backfill_of=RES-02`), `notice`/`reasons`; это исторический
  перенос, не машинный пересчёт, схема и Gate M1 не менялись.
- Документы: `docs/STATE.md`, `docs/04-capability-map.md`, `docs/questions.md`
  (`Q-0047` closed), `docs/05-nfr.md` (пометка исследовательского слоя),
  `docs/research/results-ledger.md` (правило повторного использования
  `data/archive-movement/` для exploratory-гипотез).
- Не менялись: `GateM1`, `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`,
  `ReplayRunner`, `pom.xml`, live-адаптеры, основные спеки `openspec/specs/`.
