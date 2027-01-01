-- CAP-RISK: append-only версии RiskConstitution в разрезе счёта (REQ-RISK-001,
-- REQ-CONTROL-001, ADR-0027).
--
-- Инварианты схемы:
--  * PK — uuidv7, генерируется приложением (ADR-0016).
--  * Версия уникальна в пределах счёта; история версий не переписывается
--    (методов update/delete нет намеренно).
--  * payload — JSON по openspec/schemas/risk-constitution.schema.json (значения — параметры
--    cold-конфигурации, Q-0014; в коде не зашиваются).
--  * Активная версия на момент at — последняя с effective_at <= at.

CREATE TABLE risk_constitution (
    id           UUID        NOT NULL,
    account_id   UUID        NOT NULL,
    version      TEXT        NOT NULL,
    payload      JSONB       NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    effective_at TIMESTAMPTZ NOT NULL,
    cancelled_at TIMESTAMPTZ NULL,
    CONSTRAINT pk_risk_constitution PRIMARY KEY (id),
    CONSTRAINT fk_risk_constitution_account
        FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ux_risk_constitution_account_version UNIQUE (account_id, version),
    CONSTRAINT ck_risk_constitution_version CHECK (length(trim(version)) > 0),
    CONSTRAINT ck_risk_constitution_cancel
        CHECK (cancelled_at IS NULL OR cancelled_at >= created_at)
);
COMMENT ON TABLE risk_constitution IS
    'Append-only версии RiskConstitution счёта (ADR-0027): количественные потолки и '
    'разрешённые площадки/рынки; payload — JSON по risk-constitution.schema.json.';

CREATE INDEX ix_risk_constitution_account_effective
    ON risk_constitution (account_id, effective_at);
