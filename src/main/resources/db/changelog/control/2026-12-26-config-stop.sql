-- CAP-CONTROL: версии конфигурации счёта и стоп/старт (REQ-CONTROL-001/002,
-- ADR-0004, ADR-0027).
--
-- account_config_version — append-only история версий Strategy/StakingPolicy/
-- RiskConstitution/Detector в разрезе счёта:
--  * версия уникальна в пределах (account_id, kind, version);
--  * прежние версии сохраняются; отмена ожидающего ослабления — cancelled_at;
--  * активная версия на момент at — последняя не отменённая с effective_at <= at;
--  * payload — JSON по контракту вида (risk-constitution.json/staking-policy.json).

CREATE TABLE account_config_version (
    id           UUID        NOT NULL,
    account_id   UUID        NOT NULL,
    kind         TEXT        NOT NULL,
    version      TEXT        NOT NULL,
    payload      JSONB       NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    effective_at TIMESTAMPTZ NOT NULL,
    cancelled_at TIMESTAMPTZ NULL,
    CONSTRAINT pk_account_config_version PRIMARY KEY (id),
    CONSTRAINT fk_account_config_version_account
        FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ux_account_config_version UNIQUE (account_id, kind, version),
    CONSTRAINT ck_account_config_version_kind
        CHECK (kind IN ('STRATEGY', 'STAKING_POLICY', 'RISK_CONSTITUTION', 'DETECTOR')),
    CONSTRAINT ck_account_config_version_version CHECK (length(trim(version)) > 0),
    CONSTRAINT ck_account_config_version_cancel
        CHECK (cancelled_at IS NULL OR cancelled_at >= created_at)
);
COMMENT ON TABLE account_config_version IS
    'Append-only версии конфигурации счёта (ADR-0027): Strategy/StakingPolicy/'
    'RiskConstitution/Detector; активная версия по effective_at, отмена ослабления — '
    'cancelled_at.';

CREATE INDEX ix_account_config_version_active
    ON account_config_version (account_id, kind, effective_at);
CREATE INDEX ix_account_config_version_pending
    ON account_config_version (account_id, effective_at)
    WHERE cancelled_at IS NULL;

-- Статус счёта и стоп/старт (REQ-CONTROL-002, ADR-0027).
-- ACTIVE по умолчанию (отсутствие строки = ACTIVE); стоп мгновенен, старт — с
-- задержкой (pending_start_at); ожидающий старт отменяется стопом.
CREATE TABLE account_status (
    account_id       UUID        NOT NULL,
    status           TEXT        NOT NULL,
    changed_at       TIMESTAMPTZ NOT NULL,
    reason           TEXT        NULL,
    pending_start_at TIMESTAMPTZ NULL,
    CONSTRAINT pk_account_status PRIMARY KEY (account_id),
    CONSTRAINT fk_account_status_account
        FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ck_account_status_value CHECK (status IN ('ACTIVE', 'STOPPED')),
    CONSTRAINT ck_account_status_reason
        CHECK (reason IS NULL OR reason IN ('EXHAUSTED', 'STOPPED')),
    CONSTRAINT ck_account_status_pending_start
        CHECK (pending_start_at IS NULL OR status = 'STOPPED')
);
COMMENT ON TABLE account_status IS
    'Статус счёта ACTIVE/STOPPED (ADR-0027): стоп мгновенен, старт отложен '
    '(pending_start_at); отсутствие строки означает ACTIVE.';

-- Повторный стоп после старта возможен: журнал остановов append-only по времени.
ALTER TABLE account_stop DROP CONSTRAINT pk_account_stop;
ALTER TABLE account_stop ADD CONSTRAINT pk_account_stop PRIMARY KEY (account_id, stopped_at);
