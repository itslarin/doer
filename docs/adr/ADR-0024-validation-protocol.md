---
id: ADR-0024
status: accepted
maturity: L3-implementable
updated: 2026-12-25
sources: [Q-0025, Q-0028, Q-0029, Q-0040, ADR-0010, ADR-0012, ADR-0015, ADR-0020, RES-01, REQ-FEED-007]
open_questions: [Q-0014, Q-0024]
---
# ADR-0024: Протокол валидации CAP-VALIDATE — CLV, допуск M1 и чувствительность к данным

## Контекст
`ADR-0010` сделал CLV первичной метрикой gate M1, `ADR-0012` — Shin основным методом
снятия маржи с proportional-контролем и требованием устойчивости знака, `ADR-0020` —
допуск и `PolicyCertificate` на счёт. Спекой `CAP-VALIDATE` нужно зафиксировать
протокол, который делает эти решения проверяемыми: `Q-0028` (lookback и
чувствительность), `Q-0029` (момент расчёта результата), `Q-0025` (смещение CLV из-за
исключения матчей без Pinnacle), `Q-0040` (часовой пояс и пустое `Time`). Replay-скелет
уже считает P&L и ROI, но CLV оставлен заглушкой (`ClvSkeleton.value = null`), а
проверка времени/покрытия не выровнена с этой спекой.

## Решение

1. **CLV и статистический протокол (REQ-VALIDATE-001…003).**
   - Эталон — честная вероятность закрывающей котировки Pinnacle
     (`BookmakerId=PINNACLE`, `Snapshot=CLOSING`) того же рынка и исхода; CLV ставки:
     `odds_taken × p_fair − 1`. Основной метод снятия маржи — Shin, proportional
     считается всегда; вывод допускается только при совпадении знака агрегата под
     обоими методами. Расхождение не усредняется и не разрешается выбором «лучшего».
   - Страты — рынок × лига; пул выводится только справочно (`reference_only=true`) и
     не участвует в допуске. Доверительный интервал — кластерный bootstrap по событиям
     (`fixtureId`), все ставки события входят вместе; по умолчанию 10 000 реплик и
     фиксированное зерно, которое записывается в отчёт. Значимость корректируется
     Holm-Bonferroni по числу заявленных страт.
   - Порядок разделов и проверок: калибровка (log-loss стратегии против рыночного
     baseline на покрытом подмножестве) → CLV → ROI. Провал калибровки — ранний
     стоп-сигнал, положительный вывод о крае не формируется.
   - Численный контракт: внутри расчёта допустим `Double` (корень Shin, bootstrap),
     наружу в отчёт — строки `BigDecimal`; невалидный корень Shin или неполный набор
     исходов означает «эталона нет», а не суррогат.

2. **Lookback — `Q-0028`. База 72 ч, сетка 24/48/72/120 ч.**
   - Базовое значение `prematch_lookback_hours = 72`; для допуска отчёт использует
     72 ч и консервативные 120 ч. Чувствительность считается отдельными replay-прогонами
     из сохранённого сырья при базовом offset.
   - Если положительный край есть только при `< 72` ч или знак края различается между
     72 и 120 ч — отчёт выставляет `LEAK_SUSPECTED`, допуск блокируется до расследования.
   - Альтернативы: (A) фиксированные 72 ч без сетки — дешевле, но не обнаруживает утечку
     времени; (B) подбор lookback по максимуму края — переобучение и множественное
     тестирование; (C) выбранная сетка с базой 72 и консервативным концом 120.
     Компромисс — 4 replay-прогона на параметр и отказ от «красивого» лучшего значения.

3. **Момент расчёта результата — `Q-0029`. База 48 ч, сетка 24/48/72/120 ч.**
   - Результат матча раскрывается в replay не раньше `kickoff + settlement_offset`;
     до срока результат недоступен (`PENDING`/отсутствует), матч не трактуется как
     выигрыш или проигрыш. Базовый offset — 48 ч; для допуска используются 48 ч и
     консервативные 120 ч.
   - Если вывод возможен только при offset короче 48 ч или знак/вердикт различается
     между 48 и 120 ч — `LEAK_SUSPECTED`, допуск блокируется.
   - Альтернативы: (A) считать результат сразу после kickoff — утечка; (B) фиксированные
     48 ч без сетки — нет проверки чувствительности; (C) выбрана сетка с базой 48 и
     консервативным 120. Компромисс — 4 replay-прогона по offset.

4. **Выборка без эталона Pinnacle — `Q-0025`. Исключение только из CLV, покрытие
   раскрывается.**
   - Эталон пригоден только при полном наборе закрывающих котировок Pinnacle по
     `(fixture, market)` (все исходы рынка); частичный набор и `MARKET_AVG` запрещены.
     Ставка без эталона исключается только из CLV и остаётся в ROI по полной выборке.
   - Покрытие и доля исключённых указываются по каждому сезону и рынку рядом с CLV и
     ROI (`REQ-FEED-007`). Сезон с неполным покрытием помечается ограниченным и не
     может быть единственным основанием допуска; для 25/26 покрытие Pinnacle 46%
     (исключается около 54%) — уточнение к записи `ADR-0012`, где 54% названы покрытием.
     Смещение раскрывается, а не подавляется подстановкой/взвешиванием.
   - Альтернативы: (A) подставлять `MARKET_AVG` — другой источник и систематический
     сдвиг эталона; (B) исключать такие матчи и из CLV, и из ROI — теряется
     подтверждающая метрика на полной выборке; (C) выбрано исключение только из CLV с
     обязательным покрытием и запретом единственного неполного сезона.
   - Следствие для реализации: признак `clvEligible` должен быть пригодностью по
     `(fixture, market)`, а не по матчу целиком (задача `tasks.md` 1.4).

5. **Временная база архива — `Q-0040`. `Europe/London`, пустое `Time` = 23:59 с
   признаком и чувствительностью.**
   - `Date`/`Time` архива трактуются в `Europe/London` с корректным смещением летнего и
     зимнего времени; пустое `Time` — 23:59 местного дня без переноса даты. Матч
     получает признак `kickoff_time_missing`, который доходит до отчёта
     (`input.missing_time_fixtures`); отчёт показывает чувствительность без таких
     матчей. Изменение знака/вердикта без них — `LEAK_SUSPECTED`, допуск блокируется.
   - Альтернативы: (A) UTC или naive-время — ошибка на час в период BST и на границе
     местного дня; (B) выбрасывать строки без `Time` — потеря данных и возможное
     систематическое смещение; (C) выбраны `Europe/London`, 23:59, явный признак и
     чувствительность. Компромисс — дополнительное поле в фикстуре/отчёте.

6. **Gate M1, `PolicyCertificate` и отказ.**
   - Backtest — replay того же исполнителя (`ADR-0015`). Gate M1 оценивается только по
     out-of-sample истории конкретного счёта; условия: CLV > 0 на 95%-м интервале под
     Shin и proportional (после Holm-поправки), ROI ≥ 2% net на полной выборке как
     подтверждение, калибровка не провалена, нет `LEAK_SUSPECTED`, покрытие раскрыто.
     Отдельный случай CLV > 0 при ROI ≤ 0 помечается как признак негодного эталона и
     допуска не даёт.
   - `PolicyCertificate` привязан к тройке (версия политики, версия конституции, размер
     банкролла) одного счёта; смена любого элемента или перенос на другой счёт делают
     его недействительным. Отказ возвращает коды причин и числа.
   - Сайзинг/стресс (Monte Carlo / block-bootstrap по событиям, `P(ruin)`,
     `P(просадка > X)`, максимальная требуемая ставка, `CVaR`; сценарии ROI = 0 и
     ROI = −2%) используют пороги из конституции счёта, а не из спеки (`Q-0014`).
     Прогон с `producesEvidence=false` помечается «не доказательство» и сертификата не
     даёт.
   - Контракт отчёта — `openspec/changes/archive/2026-12-25-add-validate/design/validate-report.schema.json`
     (`schema_version = validate-report-v1`, JSON Schema 2020-12), детерминированный
     порядок и `seed` в отчёте.

## Компромиссы
- Чувствительность требует 4+4 replay-прогонов (общая базовая точка) из сохранённого
  сырья; это стоимость воспроизводимости, а не отдельная логика.
- Отказ от импутации/взвешивания при отсутствии Pinnacle сохраняет риск смещения
  `R-11`: он управляется раскрытием покрытия и запретом неполного сезона как
  единственного основания, но не устраняется полностью.
- Пустое `Time` остаётся допущением 23:59; чувствительность и признак делают его
  проверяемым, но не заменяют отсутствующие данные.
- Числовые пороги конституции (`Q-0014`) и haircut живой площадки (`Q-0024`) остаются
  открытыми: они параметры, а не константы этой спеки.
- Код CAP-VALIDATE в этом срезе не пишется: сначала требования и контракт (Gate 1),
  затем реализация.

## Где реализовано/обеспечено
- Требования: `openspec/specs/validate/spec.md`
  (`REQ-VALIDATE-001`…`REQ-VALIDATE-007`, у каждого сценарии и источник; change
  архивирован в `openspec/changes/archive/2026-12-25-add-validate/`).
- Контракт: `openspec/changes/archive/2026-12-25-add-validate/design/validate-report.schema.json`,
  `openspec/changes/archive/2026-12-25-add-validate/design.md`.
- Задачи: `openspec/changes/archive/2026-12-25-add-validate/tasks.md` (разделы 1–8).
- Код (реализованы все 21 задачи, срезы 1–4):
  - контракт и модели —
    `src/main/kotlin/com/example/doer/validate/domain/ValidationModels.kt`
    (`ValidationReportDraft`, `PolicyTriple`, `ConstitutionThresholds`,
    `ValidationSample`, `isValidFor`),
    `src/main/kotlin/com/example/doer/validate/adapter/outbound/json/ValidationReportJson.kt`;
  - CLV и статистика —
    `src/main/kotlin/com/example/doer/validate/domain/MarginRemoval.kt`,
    `ClvCalculator.kt`, `ClusterBootstrap.kt`, `Strata.kt`, `Calibration.kt` (в том же
    каталоге `src/main/kotlin/com/example/doer/validate/domain/`);
  - gate M1 и сертификат —
    `src/main/kotlin/com/example/doer/validate/domain/GateM1.kt` (проверки
    калибровка → CLV → ROI, Holm, OOS, покрытие, утечки, пороги конституции; отказы с
    числами);
  - оркестрация, отчёт, сайзинг/стресс —
    `src/main/kotlin/com/example/doer/validate/application/RunSensitivity.kt`,
    `ValidationReportBuilder.kt`, `RunValidation.kt` (в том же каталоге),
    `src/main/kotlin/com/example/doer/validate/domain/SizingStress.kt` (Monte Carlo по
    событиям, `P(ruin)`, `P(drawdown > X)`, `max_required_stake`, `CVaR`, сценарии
    ROI=0/ROI=−2% на общих репликах; порог просадки из конституции счёта, в paper —
    отчётный порог `paperDrawdownThreshold`);
  - feed-шов —
    `src/main/kotlin/com/example/doer/feed/ReplayReport.kt` (сезон/лига/вероятность
    стратегии/исход рынка), `CoverageReport.kt` (`seasonMarketClv`),
    `src/main/kotlin/com/example/doer/feed/application/BuildCoverageReport.kt`,
    `src/main/kotlin/com/example/doer/feed/HistoryPort.kt` (`leagueCode`),
    `src/main/kotlin/com/example/doer/feed/adapter/inbound/replay/ReplayRunner.kt`;
    `CsvFeedAdapter.kt` уже трактует время архива как `Europe/London`, пустое `Time` —
    23:59.
  - Тесты (каталог `src/test/kotlin/com/example/doer/`): `validate/domain/GateM1Test.kt`,
    `validate/domain/SizingStressTest.kt`,
    `validate/application/ValidationReportBuilderTest.kt`,
    `validate/application/RunValidationTest.kt`, `validate/ValidateModuleTest.kt`,
    `validate/application/RunSensitivityTest.kt`,
    `validate/adapter/outbound/json/ValidationReportJsonTest.kt`,
    `validate/domain/CalibrationTest.kt`, `ClusterBootstrapTest.kt`, `StrataTest.kt`,
    `ClvCalculatorTest.kt`, `MarginRemovalTest.kt`, `feed/CoverageReportTest.kt`,
    `feed/adapter/inbound/replay/ReplayRunnerTest.kt`, `ReplaySmokeIT.kt`.
  - Закрытие среза: задачи 7.1–7.2, 8.1–8.2 выполнены (21/21). Пороги `Q-0014` —
    параметр `ConstitutionThresholds`, не константа кода.
- Документы: `docs/questions.md` (`Q-0025`, `Q-0028`, `Q-0029`, `Q-0040` закрыты),
  `docs/STATE.md`, `docs/04-capability-map.md`, `docs/05-nfr.md`,
  `docs/sessions/2026-12-25-13-add-validate.md`,
  `docs/sessions/2026-12-25-16-validate-report-gate.md`,
  `docs/sessions/2026-12-25-17-validate-sizing-stress.md`,
  `docs/sessions/2026-12-25-18-archive-add-validate.md`.
