---
id: SESSION-2026-12-26-58
status: reviewed
maturity: L2-specified
updated: 2026-12-26
sources: [STATE, ADR-0043, ADR-0040, ADR-0041, ADR-0042, RES-02, sessions/2026-12-26-51-line-movement-oos]
open_questions: [Q-0046]
---

# 2026-12-26 · 58 — отмена требования «только новые данные» для exploratory-гипотез

**Цель сессии:** по решению пользователя отменить правило «новая гипотеза —
только на новых данных» для исследовательского слоя, зафиксировав границы
(пре-регистрация, exploratory-статус, Gate M1 не меняется).
**Exit:** `ADR-0043`; поправки в `RES-02`/`hypothesis-evaluation`; обновлены
`STATE.md`/`04-capability-map.md`/сессия; код, схемы, `data/hypotheses/` и
`openspec/specs/` не менялись; коммит.

## Решили

- **Отмена правила для exploratory-слоя.** Новые пре-регистрированные
  гипотезы `validate/hypothesis` могут повторно использовать
  `data/archive-movement/` (срез 8 лиг и/или `rest/` 28 турниров). Все 36
  турниров уже задействованы: срез — exploratory сессии 50, `rest/` — OOS
  `RES-02`, backfill — сессии 55; пользователь считает архив достаточно
  большим и отменяет требование неиспользованных данных.
- **Что остаётся обязательным.** Протокол `hypothesis-protocol-v1` с правилом,
  параметрами, семейством, `family_size`, OOS-разбиением и критерием решения
  фиксируется **до** прогона; перебор порогов/подгрупп после результата для
  «спасения» гипотезы запрещён; новая гипотеза — отдельная запись/семейство.
- **Границы доказательности.** Результаты на переиспользованном архиве —
  exploratory: `gate_m1_evidence=false`, `PolicyCertificate` не выдаётся, это
  **не доказательство Gate M1**. Gate M1 по-прежнему требует независимого
  out-of-sample доказательства края и истории счёта (`ADR-0010`/`ADR-0024`);
  переиспользование данных не отменяет эту независимость.
- **Провенанс.** В `dataset.extra` протокола указываются признаки
  переиспользования (`archive_reuse=true`, `prior_family=res-02-line-movement`,
  `prior_result=REJECT_CANDIDATE`), в `sources` — `ADR-0043` и `RES-02`;
  ограничение независимости выборки указывается явно.
- **История `RES-02`.** Вердикт `REJECT_CANDIDATE`, протокол и `eval-*.json` не
  меняются; в `docs/research/line-movement-oos.md` добавлена поправка
  `ADR-0043`, действующая только для будущих гипотез.
- **Границы изменений.** Код, `pom.xml`, схемы, `data/hypotheses/`,
  `data/archive-movement/` и `openspec/specs/` не менялись; `mvn verify`
  переиспользуется из сессии 57 (359 unit + 15 IT, 0 failures/errors);
  `openspec validate --specs --strict` — 10 passed.

## Проверки

- Документы: `ADR-0043`, `docs/research/line-movement-oos.md` (поправка),
  `docs/research/hypothesis-evaluation.md`, `docs/STATE.md`,
  `docs/04-capability-map.md`, эта сессия; `openspec validate --specs --strict`
  — 10 passed; активных change нет.
- Сверка «документ ↔ репозиторий»: новые пути существуют; `data/archive-movement/`
  и `data/hypotheses/` не изменены; Gate M1/`PolicyCertificate`/live не
  затронуты.

## Отложили

- Фактическую регистрацию/прогон новой гипотезы `line-drop` на архиве — выбор
  конкретной гипотезы/рынка и пре-регистрация в сессии 59; `Q-0046`, live-API,
  оптимизация батч-запросов, `Q-0043`, `CAP-INTAKE`, `CAP-DETECT`.

## Следующий шаг

Сессия 59: выбрать новую `line-drop` гипотезу (варианты: `X1X2 home` на
существующем правиле или `OU 2.5` с расширением правила/тестами), зарегистрировать
протокол до прогона и прогнать через `LineObservationSource` + `HypothesisCli`;
результат — exploratory, не Gate M1.
