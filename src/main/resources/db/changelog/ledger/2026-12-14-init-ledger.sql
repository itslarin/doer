-- CAP-LEDGER: закрытый конверт (ADR-0006) и append-only журнал денег.
--
-- Соглашения id:
--  * PK всех таблиц — uuidv7, генерируется приложением (RFC 9562, монотонный счётчик
--    внутри мс). БД не создаёт личности записей.
--  * commit_seq — НЕ идентификатор, а штамп порядка фиксации. Получается на стороне БД
--    сознательно: БД — арбитр сериализации. Порядок присвоения совпадает с порядком
--    коммита, потому что append выполняется под блокировкой строки ledger_envelope.
--
-- Путь записи (единственный легальный, инвариант Q-0022):
--   BEGIN
--     SELECT ... FROM ledger_envelope WHERE venue_id = ? FOR UPDATE;  -- якорь сериализации
--     -- fold available из ledger_event (venue_id, commit_seq)
--     INSERT INTO ledger_event ...;                                    -- seq присваивается здесь
--   COMMIT;
-- UPDATE/DELETE событий приложением не выполняются никогда (см. LedgerPort:
-- отсутствие операций, а не проверки).

CREATE TABLE ledger_envelope (
    venue_id       TEXT           NOT NULL,
    opened_at      TIMESTAMPTZ    NOT NULL,
    initial_amount NUMERIC(24, 8) NOT NULL,
    CONSTRAINT pk_ledger_envelope PRIMARY KEY (venue_id)
);
COMMENT ON TABLE ledger_envelope IS
    'Строка-якорь append-блокировки и реестр конвертов: ровно одна строка = один закрытый конверт площадки.';

CREATE TABLE ledger_event (
    id          UUID            NOT NULL,                  -- v7, приложение
    commit_seq  BIGINT GENERATED ALWAYS AS IDENTITY,       -- порядок фиксации
    event_type  TEXT            NOT NULL,
    occurred_at TIMESTAMPTZ     NOT NULL,                  -- часы ClockPort, не wall-clock БД
    venue_id    TEXT            NOT NULL,
    order_id    TEXT,
    bundle_id   TEXT,
    payload     JSONB           NOT NULL,
    inserted_at TIMESTAMPTZ     NOT NULL DEFAULT now(),    -- wall-clock фиксации (диагностика)
    CONSTRAINT pk_ledger_event PRIMARY KEY (id),
    CONSTRAINT uq_ledger_event_commit_seq UNIQUE (commit_seq)
);
COMMENT ON TABLE ledger_event IS
    'Append-only. Fold-порядок: ORDER BY commit_seq (в пределах venue: venue_id, commit_seq). Тип DEPOSIT отсутствует.';

-- Закрытый конверт на уровне схемы: не более одного ENVELOPE_OPENED на площадку.
CREATE UNIQUE INDEX ux_ledger_event_envelope_opened
    ON ledger_event (venue_id)
    WHERE event_type = 'ENVELOPE_OPENED';

CREATE INDEX ix_ledger_event_venue_seq ON ledger_event (venue_id, commit_seq);
CREATE INDEX ix_ledger_event_order     ON ledger_event (order_id) WHERE order_id IS NOT NULL;
CREATE INDEX ix_ledger_event_occurred  ON ledger_event (occurred_at);
