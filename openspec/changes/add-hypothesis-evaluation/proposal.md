# add-hypothesis-evaluation

## Why
Проверка исследовательских гипотез сейчас живёт вне системы: ad-hoc Python-скрипты
не фиксируют протокол до прогона, не проверяют out-of-sample разбиение, не
корректируют значимость на число проверенных гипотез и не сохраняют отрицательные
результаты (сессия 51, `RES-02`). В `CAP-VALIDATE` есть CLV, страты, кластерный
bootstrap и Holm по стратам рынок×лига, но `ValidationSample` — ручной флаг, а
реестра гипотез, OOS-сплита и семейной поправки нет. Без этого слоя углубление
исследований ведёт к p-hacking и невоспроизводимым выводам.

## What Changes
- Добавляется исследовательский слой `CAP-VALIDATE` для проверки гипотез:
  - неизменяемый **пре-регистрированный протокол гипотезы** (`hypothesis-protocol-v1`):
    правило, данные, OOS-разбиение, компаратор, основная метрика, правило решения,
    семейство и `family_size`; изменение протокола после результата — новая версия
    и новое семейство;
  - **явное OOS-разбиение**: `in_sample`/`out_of_sample` задаются протоколом и
    проверяются на непустоту и непересечение; решение принимается только по
    `out_of_sample`, `in_sample` — справочно;
  - **поправка на множество гипотез** семейства (Holm-Bonferroni по
    зарегистрированному `family_size`, в дополнение к существующей поправке по
    стратам); сырые и скорректированные p-значения в отчёте;
  - **единый отчёт оценки** (`hypothesis-evaluation-v1`): выборка, ROI/CLV/покрытие,
    калибровка (если применима), компаратор, семейная поправка, решение
    `CONTINUE_RESEARCH` / `REJECT_CANDIDATE` / `INSUFFICIENT_DATA` с числами и
    причинами; пометка «не доказательство Gate M1»;
  - **append-only реестр** протоколов и результатов в репозитории; отрицательные
    результаты не удаляются.
- Оценка идёт через порт `HypothesisEvaluator` (стандартизованный набор ставок
  наблюдений); первый адаптер переиспользует существующий путь стратегия → replay →
  валидация, будущий адаптер тиковых данных (`Q-0045`) подключается без изменения
  слоя гипотез.
- Вне среза: интеграция `data/archive-movement/` в PIT-слой (`Q-0045`), новые
  стратегии/фичи, изменение Gate M1, `PolicyCertificate`, live и денежных capability.

## Capabilities

### New Capabilities
- нет.

### Modified Capabilities
- `validate`: добавляются `REQ-VALIDATE-008…011` — реестр и пре-регистрация гипотез,
  OOS-разбиение, семейная поправка на множественное тестирование, отчёт и учёт
  отрицательных результатов.

## Impact
- Спецификация: `openspec/specs/validate/spec.md` (дельта в этом change).
- Документы: `docs/adr/ADR-0040-hypothesis-evaluation.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, `docs/05-nfr.md`, `docs/questions.md` (`Q-0047`),
  сессия 52.
- Контракты: `design/hypothesis-protocol.schema.json`,
  `design/hypothesis-evaluation.schema.json`; будущий реестр `data/hypotheses/`.
- Код (после Gate 1): `validate/hypothesis` (домен, приложение, JSON, CLI);
  переиспользуются `ClvCalculator`, `Strata`, `ClusterBootstrap`, `ValidationModels`;
  `ReplayRunner`/`ArchiveRunCli`/Gate M1/денежные модули не меняются.
- Вне Impact: `CAP-FEED`/`CAP-STRATEGY`/`CAP-RISK`/`CAP-STAKING`/`CAP-EXEC`/
  `CAP-LEDGER`/`CAP-REPORT`/`CAP-INTAKE`; Gate M1 и AL-1 paper не меняются.
