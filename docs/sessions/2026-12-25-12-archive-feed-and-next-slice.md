---
id: SESSION-2026-12-25-12
status: reviewed
maturity: L2-specified
updated: 2026-12-25
sources: [STATE, add-feed, REQ-FEED-001..007, CAP-VALIDATE, Q-0025, Q-0028, Q-0029, Q-0040]
---

# 2026-12-25 · 12 — архивация `add-feed` и выбор среза `CAP-VALIDATE`

**Цель сессии (вариант A):** архивировать `add-feed` (синхронизировать
`openspec/specs/feed/spec.md`) и выбрать следующий срез тонкого исполнителя.
**Exit:** `add-feed` в архиве, основная спека `feed` создана и валидна; следующий срез,
его gate и exit criteria зафиксированы в `STATE.md`.

## Решили

- **Архивация `add-feed`:** перед архивацией в delta добавлен раздел `## Purpose`
  (чтобы основная спека не получила `TBD`-заглушку); `openspec validate add-feed --strict`
  зелёный. `openspec archive add-feed` перенёс change в
  `openspec/changes/archive/2026-12-25-add-feed/` и создал
  `openspec/specs/feed/spec.md`: 7 требований (`REQ-FEED-001`…`REQ-FEED-007`),
  все ADDED, без потерь и без delta-заголовков; `openspec validate --specs --strict`
  зелёный. Содержимое delta и design сохранено в архиве.
- **Следующий срез — `CAP-VALIDATE`:** выбран приоритетом над `CAP-EXEC`/`CAP-RISK` и
  хвостом `CAP-CONTROL`: без CLV-метрики (`ADR-0012`, `ADR-0010`) replay-скелет не может
  ничего доказать для gate M1. Gate 1 `CAP-VALIDATE` — зрелость ≥ L3, отсутствие
  блокирующих `Q`, сценарий и источник у каждого требования, `--strict` зелёный.
  Срез стартует с решений по `Q-0028`, `Q-0029`, `Q-0025` (и проверки `Q-0040`).
- **Документы:** `STATE.md` обновлён: фаза, таблица зрелости (спека `feed` и архив),
  раздел открытых вопросов, цель/exit следующей сессии. `add-accounts` остаётся
  незавершённым (28/35 задач, `--strict` зелёный) — не выбран в текущий срез.

## Отложили

- Реализация CLV-метрики Shin и допуска — после спеки `CAP-VALIDATE` (Gate 1).
- Хвост `add-accounts`: 7 задач `CAP-CONTROL` (роли/`AccountMembership`, журнал открытий,
  холодная конфигурация барьеров, отчёт).
- Срезы `CAP-EXEC`/`CAP-RISK` — блокируются `Q-0039`/`Q-0022` на Gate 1; `CAP-REPORT` —
  после появления первичной метрики.

## Следующий шаг

Сессия 13: спека `CAP-VALIDATE` — закрыть/оформить `Q-0028` (lookback), `Q-0029`
(момент расчёта), `Q-0025` (выборка без Pinnacle), проверить `Q-0040` (часовая зона и
пустое `Time`); change `add-validate` с delta `validate/spec.md` и `--strict` зелёный.

## Проверки

`openspec validate add-feed --strict` — до архивации зелёный; после архивации
`openspec validate --specs --strict` — 1 passed (spec/feed), 0 failed; `openspec list` —
`add-feed` отсутствует в активных changes, `add-accounts` 28/35. Код не менялся,
`mvn test` не перезапускался. Ветка `main`.
