-- CAP-LEDGER: закрытый конверт (ADR-0006) и append-only журнал денег.
--
-- Конверт ЕДИНСТВЕННЫЙ и глобальный (инвариант 6): 300k — это конверт системы,
-- не площадки. Балансы площадок — проекции/субсчета; перетоки средств между
-- площадками — будущие события FUNDS_ALLOCATED / FUNDS_RETURNED (не пополнение:
-- сумма конверта от переводов не меняется). Per-venue конверты отвергнуты:
-- «открыть новую площадку» стало бы легальным DEPOSIT.
--
-- Конвенции (ADR-0016):
--  * PK — uuidv7, генерируется приложением; БД не создаёт личности записей.
--  * commit_seq — НЕ id, а штамп глобального порядка фиксации. Append сериализуется
--    локом единственной строки конверта, поэтому порядок присвоения seq совпадает
--    с порядком коммитов глобально; per-venue порядок = ограничение глобального.
--
-- Путь записи (единственный легальный):
--   BEGIN
--     SELECT id FROM ledger_envelope WHERE id = 1 FOR UPDATE;  -- глобальный якорь
--     -- fold bankroll/available из ledger_event по commit_seq
--     INSERT INTO ledger_event ...;
--   COMMIT;
-- UPDATE/DELETE событий приложением не выполняются никогда.

CREATE TABLE ledger_envelope (
    id             INT            NOT NULL,
    opened_at      TIMESTAMPTZ    NOT NULL,
    initial_amount NUMERIC(24, 8) NOT NULL,
    CONSTRAINT pk_ledger_envelope PRIMARY KEY (id),
    CONSTRAINT ck_ledger_envelope_singleton CHECK (id = 1)
);
COMMENT ON TABLE ledger_envelope IS
    'Единственный закрытый конверт системы + якорная строка append-блокировки.
     Пополнения нет: строка одна, сумма фиксирована genesis-событием.';

CREATE TABLE ledger_event (
    id          UUID            NOT NULL,               -- v7, приложение
    commit_seq  BIGINT GENERATED ALWAYS AS IDENTITY,    -- глобальный порядок фиксации
    event_type  TEXT            NOT NULL,
    occurred_at TIMESTAMPTZ     NOT NULL,               -- часы ClockPort, не wall-clock БД
    venue_id    TEXT,                                   -- NULL для глобальных событий (ENVELOPE_OPENED)
    order_id    TEXT,
    bundle_id   TEXT,
    payload     JSONB           NOT NULL,
    inserted_at TIMESTAMPTZ     NOT NULL DEFAULT now(), -- wall-clock фиксации (диагностика)
    CONSTRAINT pk_ledger_event PRIMARY KEY (id),
    CONSTRAINT uq_ledger_event_commit_seq UNIQUE (commit_seq)
);
COMMENT ON TABLE ledger_event IS
    'Append-only. Типа DEPOSIT не существует. Fold: ORDER BY commit_seq (глобальный);
     в пределах venue — фильтр venue_id.';

-- Закрытый конверт на уровне схемы: не более одного ENVELOPE_OPENED на всё таблицу —
-- без деления на venue, чтобы «новая площадка» не рождала средств.
CREATE UNIQUE INDEX ux_ledger_event_envelope_opened
    ON ledger_event (event_type)
    WHERE event_type = 'ENVELOPE_OPENED';

CREATE INDEX ix_ledger_event_venue_seq ON ledger_event (venue_id, commit_seq);
CREATE INDEX ix_ledger_event_order     ON ledger_event (order_id) WHERE order_id IS NOT NULL;
CREATE INDEX ix_ledger_event_occurred  ON ledger_event (occurred_at);
