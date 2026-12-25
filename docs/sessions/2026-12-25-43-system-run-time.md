---
id: SESSION-2026-12-25-43
status: reviewed
maturity: L3-implementable
updated: 2026-12-25
sources: [STATE, ADR-0034, ADR-0033, ADR-0031, REQ-STRATEGY-008, REQ-STRATEGY-009, sessions/2026-12-25-42-run-results-in-repo]
---

# 2026-12-25 · 43 — системное время прогона вместо `--generated-at`

**Цель сессии:** убрать ручной параметр `--generated-at` из CLI запуска, чтобы
время генерации, `retrievedAt` и имя версии `--runs-dir` брались из системного
времени UTC и не зависели от ошибки оператора.
**Exit:** `--generated-at` удалён (передача — явная ошибка); системное время
фиксируется один раз на прогон; тесты/README/ADR-0034/STATE/сессия/коммит
обновлены; `mvn verify` и `openspec validate --specs --strict` зелёные.

## Решили

- **`ArchiveRunCli` без `--generated-at`.** `generatedAt = Instant.now().truncatedTo(SECONDS)`
  (UTC) берётся один раз в начале прогона и используется для
  `ValidationReport.generated_at`, `run-manifest.json.generated_at`,
  `ArchiveCsvFile.retrievedAt` и имени каталога `--runs-dir`
  (`uuuu-MM-dd'T'HH-mm-ss'Z'`, суффикс `-2`, … при совпадении секунды).
  Явная передача `--generated-at` завершается `IllegalArgumentException` с
  пояснением, чтобы старые команды не создавали иллюзию учтённого флага.
- **`ADR-0034` и change `use-system-run-time`.** Дельта `MODIFIED` для
  `REQ-STRATEGY-008` (детерминизм отчётов кроме системного `generated_at` +
  сценарий системного времени) и `REQ-STRATEGY-009` (два запуска подряд дают
  уникальные каталоги с системным временем). Архивные контракты
  `validate-report-v1`/`coverage-report-v1`/`archive-run-manifest-v1` не
  меняются; исторические версии `data/runs/2026-12-25T20-00-00Z` и
  `...21-00-00Z` не переписываются.
- **Тесты.** `ArchiveRunCliTest`: системное время в окне `before..after`,
  сравнение отчётов с маскированием `generated_at`, `--runs-dir` создаёт две
  уникальные версии с датой/временем в имени, манифест согласован с именем
  каталога, `--generated-at` отклоняется. Дополнение: 264 unit + 15 IT.
- **Документы.** `data/runs/README.md` и `data/archive/README.md` — команды без
  `--generated-at`, описание системного времени; `ADR-0033` уточнён ссылкой на
  `ADR-0034`; `STATE.md`/`04-capability-map.md`/сессия 43/коммит обновлены;
  change `use-system-run-time` архивирован.

## Отложили

- Gate M1 не пройден (полный прогон `REFUSED`); live/реальные деньги —
  `ADR-0013`. `Q-0043` (параметры baseline) и `Q-0044` (политика хранения
  версий) остаются deferred.
- Выбор следующего среза/шага — сессия 44 (`CAP-INTAKE` после снятия
  `Q-0007`/`Q-0019`/`Q-0004`, итерация baseline/калибровки, `CAP-DETECT`).

## Следующий шаг

Сессия 44: выбрать следующий срез/шаг и Gate 1/exit criteria в `STATE.md`;
новые прогоны запускать с `--runs-dir data/runs` без параметра времени.

## Проверки

- `openspec validate use-system-run-time --strict` — valid (до архивации);
  `openspec validate --specs --strict` — 10 passed, 0 failed; активных change нет.
- `mvn verify` — 264 unit + 15 IT, 0 failures/errors.
- `ArchiveRunCliTest`: системное время в отчётах/манифесте/имени каталога;
  повторный запуск сохраняет обе версии; `--generated-at` отклонён.
