-- CAP-LEDGER / ADR-0017: счета как изолированные закрытые банкроллы.
--
-- Счёт (account) — граница изоляции: у каждого счёта ровно один genesis
-- ENVELOPE_OPENED со своей суммой и моментом; сумма живёт только в событии
-- (NFR-03), таблица account денежных полей не содержит.
-- Пополнение существующего счёта и переводы между счетами невыразимы: события
-- DEPOSIT не существует; FUNDS_ALLOCATED / FUNDS_RETURNED — только перетоки
-- внутри одного счёта между venue-субсчетами.
--
-- Старая миграция 2026-12-14-init-ledger.sql не переписывается. На момент этой
-- миграции ledger_event пуст (адаптер ledger ещё не реализован), поэтому
-- account_id вводится как NOT NULL без backfill.
--
-- Конвенции (ADR-0016 / ADR-0017):
--  * PK — uuidv7, генерируется приложением (account.id в т.ч.).
--  * ledger_event.commit_seq — глобальный identity, не id. Порядок коммитов
--    гарантируется в пределах потока счёта; кросс-счётных проекций нет.
--  * append счёта сериализуется локом его строки-якоря ledger_envelope_anchor
--    (FOR UPDATE, строка на счёт).
--  * путь записи (единственный легальный):
--      BEGIN
--        SELECT account_id FROM ledger_envelope_anchor
--         WHERE account_id = ? FOR UPDATE;
--        -- fold по account_id ORDER BY commit_seq
--        INSERT INTO ledger_event (..., account_id, ...) ...;
--      COMMIT;
--  * открытие счёта: INSERT account + INSERT ledger_envelope_anchor (та же
--    транзакция) + обычный append EnvelopeOpened через путь выше.

CREATE TABLE account (
    id         UUID        NOT NULL,                       -- v7, приложение
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),         -- wall-clock регистрации
    CONSTRAINT pk_account PRIMARY KEY (id)
);
COMMENT ON TABLE account IS
    'Счёт — изолированный закрытый банкролл (ADR-0017). Денежных полей нет: '
    'сумма и момент открытия живут только в событии EnvelopeOpened.';

ALTER TABLE ledger_event
    ADD COLUMN account_id UUID NOT NULL,
    ADD CONSTRAINT fk_ledger_event_account
        FOREIGN KEY (account_id) REFERENCES account (id);
COMMENT ON COLUMN ledger_event.account_id IS
    'Счёт (ADR-0017); каждое событие принадлежит ровно одному счёту.';
COMMENT ON TABLE ledger_event IS
    'Append-only. Каждое событие принадлежит счёту (account_id NOT NULL). '
    'Типа DEPOSIT не существует. Fold: WHERE account_id = ? ORDER BY commit_seq.';

-- Якорь сериализации append: теперь строка на счёт (денежных полей нет).
-- Прежняя таблица содержала только сид-строку (id = 1) и не хранила фактов о
-- деньгах; после перехода якорная строка создаётся вместе со счётом.
DROP TABLE ledger_envelope_anchor;
CREATE TABLE ledger_envelope_anchor (
    account_id UUID NOT NULL,
    CONSTRAINT pk_ledger_envelope_anchor PRIMARY KEY (account_id),
    CONSTRAINT fk_ledger_envelope_anchor_account
        FOREIGN KEY (account_id) REFERENCES account (id)
);
COMMENT ON TABLE ledger_envelope_anchor IS
    'Строка-якорь append-блокировки одного счёта. Денежных полей нет: сумма и '
    'момент открытия живут только в событии EnvelopeOpened.';

-- Закрытый конверт на уровне счёта: не более одного ENVELOPE_OPENED на счёт.
DROP INDEX ux_ledger_event_envelope_opened;
CREATE UNIQUE INDEX ux_ledger_event_envelope_opened_per_account
    ON ledger_event (account_id)
    WHERE event_type = 'ENVELOPE_OPENED';

-- Индексы проекций: ведущий account_id, затем venue / order / время.
DROP INDEX ix_ledger_event_venue_seq;
CREATE INDEX ix_ledger_event_account_venue_seq
    ON ledger_event (account_id, venue_id, commit_seq);

DROP INDEX ix_ledger_event_order;
CREATE INDEX ix_ledger_event_account_order
    ON ledger_event (account_id, order_id)
    WHERE order_id IS NOT NULL;

DROP INDEX ix_ledger_event_occurred;
CREATE INDEX ix_ledger_event_account_occurred
    ON ledger_event (account_id, occurred_at);
