# Реестр гипотез (`data/hypotheses/`)

Append-only хранилище пре-регистрированных протоколов гипотез и отчётов их
оценки (`ADR-0040`, `REQ-VALIDATE-008…011`).

## Структура

```
data/hypotheses/
  <family-id>/
    <hypothesis-id>/
      protocol-v<N>.json
      eval-<UTC timestamp>-<12 символов protocol_hash>.json
```

- `protocol-v<N>.json` — протокол `hypothesis-protocol-v1`; создаётся до прогона
  (`HypothesisCli register`), существующие файлы не перезаписываются.
- `eval-*.json` — отчёт `hypothesis-evaluation-v1`; создаётся только для
  зарегистрированного протокола (`HypothesisCli evaluate`). Отрицательные
  результаты и `INSUFFICIENT_DATA` сохраняются наравне с положительными.
- Сырые данные (тики, матчи, ставки) здесь **не хранятся**: только протоколы,
  отчёты, хэши (`protocol_hash`, `input_hash`) и версия источника.

## Текущие записи

- `res-02-line-movement/away-open-to-h1-drop-0.03/` — исторический backfill
  `RES-02` (сессия 55, `Q-0047` закрыт): протокол `protocol-v1.json`
  (пре-регистрация `4fbe91d`, восстановлена из
  `docs/research/line-movement-oos.md`) и отчёт
  `eval-20261226T145814Z-544a589d1006.json` (`REJECT_CANDIDATE`,
  `gate_m1_evidence=false`). Явно помечен как **исторический перенос, не
  машинный пересчёт**: `dataset.extra.backfill=true`, `backfill_of=RES-02`,
  `historical_*_commit`; `roi_bootstrap` — исходный cluster-robust 95% CI,
  `raw_p` реконструировано из сохранённых чисел, CLV Shin/proportional = `null`,
  `in_sample` — нулевые метрики-заглушка; `input_hash` — sha256 manifest-строк
  двух использованных Parquet, а не `EvaluateHypothesis.inputHash`. Подробности
  и ограничения — в `notice`/`reasons` отчёта и
  `docs/sessions/2026-12-26-55-backfill-res02.md`.

## Правила

- Запись только новым файлом (`CREATE_NEW`); повторная запись/коллизия имени —
  ошибка, прежний файл не меняется.
- Изменение протокола после результата — новая версия и новое семейство.
- Перед оценкой и записью `HypothesisCli`/`FileHypothesisRegistry` валидируют
  инварианты реестра (`HypothesisRegistryValidator`): уникальность `(id, version)`,
  `family_size ≥ числа протоколов семейства`, одна версия гипотезы на семейство,
  ссылка отчёта на существующий протокол и совпадение `protocol_hash`.
- `family_size` из протокола — знаменатель семейной поправки Holm; ещё не
  оценённые гипотезы учитываются как `p = 1`.
- Отчёт помечен `gate_m1_evidence = false` и не является доказательством Gate M1;
  `PolicyCertificate` не выдаётся.
- Backfill исторической проверки — только отдельная data-задача с явной
  provenance-пометкой; он не заменяет пре-регистрацию новых гипотез и не
  создаёт доказательства Gate M1.

## Границы

- Тиковый/Parquet-архив движения линий (`data/archive-movement/`) в реестр и в
  `ObservationSource` пока не подключён — отдельный change по `Q-0045`.
- Новые гипотезы движения линии проверяются только через пре-регистрированный
  `hypothesis-protocol-v1` на данных, не использованных для выбора гипотезы;
  `RES-02` после backfill остаётся отклонённым кандидатом и в стратегию/бэктест
  не переносится.
