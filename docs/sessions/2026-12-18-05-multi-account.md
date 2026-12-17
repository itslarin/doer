# 2026-12-18 · 05 — модель множества счетов

**Решили:** счёт — изолированный закрытый банкролл (`ADR-0017`, закрывает `Q-0031`):
у каждого счёта свой genesis `EnvelopeOpened`, своя конституция, политика сайзинга,
лимиты, `PolicyCertificate`, отчётность и track record; пополнение существующего счёта
и переводы между счетами вне модели. `ADR-0017` → accepted; `ADR-0006` → superseded;
`ADR-0016` уточнён (якорь `ledger_envelope_anchor` — строка на счёт, `commit_seq`
глобальный identity с гарантией порядка в потоке счёта, уникальность genesis по
`account_id`). Discovery-документы (`00-vision` инвариант 6, `01-scope` + `R-12`,
`02-glossary`, `03-domain-model`, `04-capability-map`, `05-nfr`) переведены в разрез
счёта; в `questions.md` добавлены `Q-0032`, `Q-0033`, `Q-0034`.

Записан OpenSpec change `add-accounts` (proposal, дельты ledger/risk/staking/exec/control/report,
tasks; требования получили RFC 2119-маркер `MUST`). В коде/схеме: миграция
`db/changelog/ledger/2026-12-18-accounts.sql` (таблица `account`, `ledger_event.account_id
NOT NULL`, якорь на счёт, уникальный индекс genesis по `account_id`, индексы с ведущим
`account_id`) подключена в `db.changelog-master.yaml`; `shared/Model.kt` (`AccountId`,
`accountId` во всех намерениях/заявках/событиях, ID-поля с суффиксом `Id`); порты
`LedgerPort`, `RiskPort`, `StakingPort`, `VenuePort`, а также ID-параметры `PricePort`,
`HistoryPort`, `StrategyPort` приведены в разрез счёта; добавлен `AccountModelTest`.
`mvn test` зелёный; `openspec validate add-accounts --strict` зелёный.

**Отложили:** реальный прогон миграций на чистом Postgres; тесты изоляции/уникальности
genesis и порядка на уровне схемы/репозитория — до ledger-адаптера; `Q-0032` (новый счёт
после исчерпания), `Q-0033` (область M1/`PolicyCertificate`/M4), `Q-0034` (открытие счёта
vs `NFR-05`/M2); исправление `add-feed` под `openspec validate --strict` (те же warning
о `SHALL`/`MUST` в русских требованиях).

**Следующий шаг:** сессия кода тонкого скелета по exit-критериям `STATE.md`: ledger-адаптер
в разрезе `accountId`, `feed-csv`, `PaperVenueAdapter`, replay.
