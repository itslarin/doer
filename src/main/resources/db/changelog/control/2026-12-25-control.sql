-- CAP-CONTROL / CAP-REPORT: роли, членство, холодная конфигурация барьеров
-- открытия и append-only журнал открытий (ADR-0022, ADR-0023, ADR-0017, ADR-0018,
-- ADR-0019).
--
-- Инварианты схемы:
--  * PK — uuidv7, генерируется приложением (ADR-0016).
--  * У счёта ровно один OWNER (частичный уникальный индекс по account_id).
--  * Право ACCOUNT_OPEN в таблицы не входит: оно вне доменной модели, задаётся
--    bootstrap-конфигурацией развёртывания (ADR-0022).
--  * Журнал открытий append-only и не является денежной проекцией: денег в
--    account/ledger не меняет, в счётчик касаний NFR-05/M2 не входит (ADR-0023).
--  * Параметры барьеров хранятся версиями в холодной конфигурации; числовые
--    значения не зашиты (Q-0038) и могут быть NULL (в paper допустимо, в live
--    незаданный параметр = отказ).
--  * account_opening хранит снимок версии и значений параметров на момент открытия.

CREATE TABLE control_user (
    id         UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT pk_control_user PRIMARY KEY (id)
);
COMMENT ON TABLE control_user IS
    'Пользователь — субъект доступа (ADR-0022). Аутентификация вне доменной модели; '
    'право ACCOUNT_OPEN хранится вне таблицы (bootstrap-конфигурация).';

CREATE TABLE account_membership (
    account_id UUID        NOT NULL,
    user_id    UUID        NOT NULL,
    role       TEXT        NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT pk_account_membership PRIMARY KEY (account_id, user_id),
    CONSTRAINT fk_account_membership_account
        FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT fk_account_membership_user
        FOREIGN KEY (user_id) REFERENCES control_user (id),
    CONSTRAINT ck_account_membership_role CHECK (role IN ('OWNER', 'WORK', 'VIEW'))
);
COMMENT ON TABLE account_membership IS
    'Членство User × Account × Role (OWNER/WORK/VIEW); ровно один OWNER на счёт (ADR-0022).';

CREATE UNIQUE INDEX ux_account_membership_owner
    ON account_membership (account_id)
    WHERE role = 'OWNER';
CREATE INDEX ix_account_membership_user
    ON account_membership (user_id);

CREATE TABLE opening_barrier_config (
    id                      UUID        NOT NULL,
    version                 BIGINT      NOT NULL,
    max_openings            INTEGER,
    opening_window_seconds  BIGINT,
    min_interval_seconds    BIGINT,
    post_stop_delay_seconds BIGINT,
    min_genesis_amount      NUMERIC,
    created_at              TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_opening_barrier_config PRIMARY KEY (id),
    CONSTRAINT ux_opening_barrier_config_version UNIQUE (version),
    CONSTRAINT ck_barrier_max_openings CHECK (max_openings IS NULL OR max_openings > 0),
    CONSTRAINT ck_barrier_window CHECK (opening_window_seconds IS NULL OR opening_window_seconds > 0),
    CONSTRAINT ck_barrier_window_pair
        CHECK ((max_openings IS NULL) = (opening_window_seconds IS NULL)),
    CONSTRAINT ck_barrier_min_interval
        CHECK (min_interval_seconds IS NULL OR min_interval_seconds >= 0),
    CONSTRAINT ck_barrier_post_stop_delay
        CHECK (post_stop_delay_seconds IS NULL OR post_stop_delay_seconds >= 0),
    CONSTRAINT ck_barrier_min_genesis
        CHECK (min_genesis_amount IS NULL OR min_genesis_amount >= 0)
);
COMMENT ON TABLE opening_barrier_config IS
    'Версии холодной конфигурации барьеров открытия (ADR-0023). NULL-параметр в paper '
    'пропускается, в live означает отказ открытия (fail closed); значения — Q-0038.';

CREATE TABLE account_opening (
    id                          UUID        NOT NULL,
    account_id                  UUID        NOT NULL,
    actor_id                    UUID        NOT NULL,
    owner_id                    UUID        NOT NULL,
    opened_at                   TIMESTAMPTZ NOT NULL,
    genesis_amount              NUMERIC     NOT NULL,
    barrier_config_version      BIGINT      NOT NULL,
    max_openings                INTEGER,
    opening_window_seconds      BIGINT,
    min_interval_seconds        BIGINT,
    post_stop_delay_seconds     BIGINT,
    min_genesis_amount          NUMERIC,
    related_stopped_account_id  UUID,
    CONSTRAINT pk_account_opening PRIMARY KEY (id),
    CONSTRAINT fk_account_opening_account
        FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT fk_account_opening_actor
        FOREIGN KEY (actor_id) REFERENCES control_user (id),
    CONSTRAINT fk_account_opening_owner
        FOREIGN KEY (owner_id) REFERENCES control_user (id),
    CONSTRAINT fk_account_opening_related
        FOREIGN KEY (related_stopped_account_id) REFERENCES account (id),
    CONSTRAINT ux_account_opening_account UNIQUE (account_id),
    CONSTRAINT ck_account_opening_genesis CHECK (genesis_amount > 0)
);
COMMENT ON TABLE account_opening IS
    'Append-only журнал успешных открытий счетов (ADR-0023): снимок параметров '
    'барьеров и ссылка на связанный остановленный/исчерпанный счёт. Не денежная '
    'проекция и не касание NFR-05/M2; отказ в открытии запись не создаёт.';

CREATE INDEX ix_account_opening_actor_time
    ON account_opening (actor_id, opened_at);
CREATE INDEX ix_account_opening_owner_time
    ON account_opening (owner_id, opened_at);

CREATE TABLE account_stop (
    account_id   UUID        NOT NULL,
    owner_id     UUID        NOT NULL,
    initiator_id UUID,
    stopped_at   TIMESTAMPTZ NOT NULL,
    reason       TEXT        NOT NULL,
    CONSTRAINT pk_account_stop PRIMARY KEY (account_id),
    CONSTRAINT fk_account_stop_account
        FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT fk_account_stop_owner
        FOREIGN KEY (owner_id) REFERENCES control_user (id),
    CONSTRAINT fk_account_stop_initiator
        FOREIGN KEY (initiator_id) REFERENCES control_user (id),
    CONSTRAINT ck_account_stop_reason CHECK (reason IN ('EXHAUSTED', 'STOPPED'))
);
COMMENT ON TABLE account_stop IS
    'Факт исчерпания/останова счёта для барьера post_stop_delay (ADR-0023). '
    'Сам стоп с отменой ордеров и освобождением резерва — REQ-CONTROL-002, вне среза.';
CREATE INDEX ix_account_stop_owner_time
    ON account_stop (owner_id, stopped_at);
CREATE INDEX ix_account_stop_initiator_time
    ON account_stop (initiator_id, stopped_at);
