-- CAP-REPORT: append-only track record Source/Strategy в разрезе счёта
-- (REQ-REPORT-002, ADR-0028).
--
-- Инварианты схемы:
--  * PK — uuidv7, генерируется приложением (ADR-0016).
--  * Каждая запись принадлежит одному счёту (account_id NOT NULL, FK на account);
--    кросс-счётная атрибуция невыразима.
--  * Стратегия и источник — строки без FK: версия стратегии не переписывается при
--    смене конфигурации; сущность Source появится с CAP-INTAKE.
--  * turnover/realized_pnl допустимы только для COMPOSED (проверка CHECK).
--  * Методов update/delete нет намеренно: история append-only.

CREATE TABLE track_record_entry (
    id                UUID           NOT NULL,
    account_id        UUID           NOT NULL,
    source_id         TEXT           NOT NULL,
    strategy_version  TEXT           NOT NULL,
    recommendation_id TEXT           NOT NULL,
    bundle_id         TEXT           NULL,
    order_id          UUID           NULL,
    recorded_at       TIMESTAMPTZ    NOT NULL,
    outcome           TEXT           NOT NULL,
    strategy_decision TEXT           NOT NULL,
    turnover          NUMERIC(24, 8) NOT NULL DEFAULT 0,
    realized_pnl      NUMERIC(24, 8) NOT NULL DEFAULT 0,
    CONSTRAINT pk_track_record_entry PRIMARY KEY (id),
    CONSTRAINT fk_track_record_entry_account
        FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ck_track_record_entry_source CHECK (length(btrim(source_id)) > 0),
    CONSTRAINT ck_track_record_entry_strategy CHECK (length(btrim(strategy_version)) > 0),
    CONSTRAINT ck_track_record_entry_recommendation CHECK (length(btrim(recommendation_id)) > 0),
    CONSTRAINT ck_track_record_entry_outcome
        CHECK (outcome IN ('WON', 'LOST', 'NOT_ACTIONABLE', 'UNRESOLVED')),
    CONSTRAINT ck_track_record_entry_decision
        CHECK (strategy_decision IN ('COMPOSED', 'REFUSED', 'NOT_APPLICABLE')),
    CONSTRAINT ck_track_record_entry_turnover CHECK (turnover >= 0),
    CONSTRAINT ck_track_record_entry_composed_money
        CHECK (strategy_decision = 'COMPOSED' OR (turnover = 0 AND realized_pnl = 0))
);
COMMENT ON TABLE track_record_entry IS
    'Append-only track record Source/Strategy в разрезе счёта (ADR-0028): исход '
    'рекомендации, решение стратегии, оборот и P&L композиции; отказ композиции '
    'не портит статистику источника.';

CREATE INDEX ix_track_record_entry_account_recorded
    ON track_record_entry (account_id, recorded_at, id);
