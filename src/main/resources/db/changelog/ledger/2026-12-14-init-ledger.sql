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
--     SELECT id FROM ledger_envelope_anchor WHERE id = 1 FOR UPDATE;  -- глобальный якорь
--     -- fold bankroll/available из ledger_event по commit_seq
--     INSERT INTO ledger_event ...;
--   COMMIT;
-- Genesis идёт тем же путём: lock anchor → INSERT EnvelopeOpened (якорь уже есть из миграции).
-- UPDATE/DELETE событий приложением не выполняются никогда.

-- Якорь сериализации, не носитель данных: ни суммы, ни даты — деньги только в
-- ledger_event (NFR-03: проекция = свёртка событий, replay самодостаточен).
-- initial_amount/opened_at отсюда удалены сознательно: их единственный дом —
-- событие EnvelopeOpened (ADR-0006, ADR-0016).
CREATE TABLE ledger_envelope_anchor (
    id INT NOT NULL,
    CONSTRAINT pk_ledger_envelope_anchor PRIMARY KEY (id),
    CONSTRAINT ck_ledger_envelope_anchor_singleton CHECK (id = 1)
);
COMMENT ON TABLE ledger_envelope_anchor IS
    'Единственная строка-якорь append-блокировки закрытого конверта. Денежных полей нет: '
    'сумма и момент открытия живут только в событии EnvelopeOpened.';

-- Якорь существует с момента миграции — это рукоять блокировки, не факт о деньгах.
-- «Конверт открыт» = наличие события EnvelopeOpened (unique-индекс ниже), не наличие строки.
INSERT INTO ledger_envelope_anchor (id) VALUES (1);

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
