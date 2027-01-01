-- CAP-STAKING: append-only версии StakingPolicy в разрезе счёта (REQ-STAKING-002,
-- REQ-CONTROL-001, ADR-0027).
--
-- Инварианты схемы:
--  * PK — uuidv7, генерируется приложением (ADR-0016).
--  * Версия политики уникальна в пределах (account_id, name, version); история
--    не переписывается (update/delete нет намеренно).
--  * payload — JSON по openspec/schemas/staking-policy-config.schema.json (дескриптор и явные
--    параметры; fraction_of_available без дефолта в коде).
--  * Активная версия на момент at — последняя с effective_at <= at.

CREATE TABLE staking_policy_config (
    id             UUID        NOT NULL,
    account_id     UUID        NOT NULL,
    policy_name    TEXT        NOT NULL,
    policy_version TEXT        NOT NULL,
    payload        JSONB       NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL,
    effective_at   TIMESTAMPTZ NOT NULL,
    cancelled_at   TIMESTAMPTZ NULL,
    CONSTRAINT pk_staking_policy_config PRIMARY KEY (id),
    CONSTRAINT fk_staking_policy_config_account
        FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ux_staking_policy_config UNIQUE (account_id, policy_name, policy_version),
    CONSTRAINT ck_staking_policy_config_name CHECK (length(trim(policy_name)) > 0),
    CONSTRAINT ck_staking_policy_config_version CHECK (length(trim(policy_version)) > 0),
    CONSTRAINT ck_staking_policy_config_cancel
        CHECK (cancelled_at IS NULL OR cancelled_at >= created_at)
);
COMMENT ON TABLE staking_policy_config IS
    'Append-only версии StakingPolicy счёта (ADR-0027): дескриптор (name, version) и '
    'параметры; payload — JSON по staking-policy-config.schema.json.';

CREATE INDEX ix_staking_policy_config_account_effective
    ON staking_policy_config (account_id, effective_at);
