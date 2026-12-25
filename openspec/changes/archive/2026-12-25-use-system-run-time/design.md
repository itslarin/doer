# Design: use-system-run-time

## Контекст

`ArchiveRunCli` (`ADR-0031`) требовал `--generated-at`; `ADR-0033` использовал
его для имени версии `--runs-dir`. Ручной параметр — источник ошибок
(опечатки, забытая дата/часовой пояс). Нужно системное время UTC, но
детерминизм метрик/отчётов сохранить.

## Решение

1. В `ArchiveRunCli.main`:
   - если в аргументах есть `generated-at` — `require` с ошибкой
     «`--generated-at` удалён: время генерации берётся системное (UTC)»;
   - иначе `val generatedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS)`
     один раз в начале прогона;
   - это значение идёт в `ArchiveCsvFile.retrievedAt`, `ArchiveRunRequest.generatedAt`
     (`ValidationReport.generatedAt`), `run-manifest.json.generated_at` и
     `createRunDir` (имя `uuuu-MM-dd'T'HH-mm-ss'Z'`, суффикс `-2`, …).
2. Тесты `ArchiveRunCliTest`:
   - убрать `--generated-at`;
   - детерминизм сравнивать с маскированием `"generated_at"`; проверять, что
     системное время в окне `before..after`;
   - `--runs-dir`: имена соответствуют regex даты/времени, два запуска дают два
     каталога, манифест содержит то же системное время, что и имя;
   - отдельный тест: передача `--generated-at` → `IllegalArgumentException`.
3. Документы/команды: убрать `--generated-at` из `data/runs/README.md`,
   `data/archive/README.md`; `ADR-0034` фиксирует решение и уточняет
   `ADR-0031`/`ADR-0033`; исторические версии `data/runs` не переписываются.
4. Спека: `REQ-STRATEGY-008` (детерминизм кроме `generated_at` + сценарий
   системного времени) и `REQ-STRATEGY-009` (два запуска → уникальные каталоги
   с системным временем) — дельта `MODIFIED` в change.

## Risks / Trade-offs

- Метки времени зависят от системных часов машины; для paper-прогона приемлемо.
- Два запуска в одну секунду дают суффикс `-2` (явно, без перезаписи).
- Исторические версии с ручными метками сохраняются; новые — системные.

## Migration Plan

1. `ADR-0034`; change `use-system-run-time` (proposal, MODIFIED `strategy`,
   design, tasks); `openspec validate use-system-run-time --strict`.
2. Код/тесты `ArchiveRunCli`; `mvn verify`.
3. Синхронизировать `openspec/specs/strategy/spec.md`, обновить README/STATE/
   сессию 43, архивировать change, коммит.

Откат: вернуть чтение `--generated-at` и передачу его в существующие точки;
контракты отчётов не меняются.
