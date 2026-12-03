CREATE SCHEMA IF NOT EXISTS cognitedu_master;
REVOKE ALL ON SCHEMA cognitedu_master FROM PUBLIC;

CREATE TABLE IF NOT EXISTS cognitedu_master.network (
    id uuid PRIMARY KEY,
    name varchar(200) NOT NULL UNIQUE,
    active boolean NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS cognitedu_master.tenant (
    id uuid PRIMARY KEY,
    schema_name varchar(63) NOT NULL UNIQUE
        CHECK (schema_name ~ '^[a-z][a-z0-9_]{0,62}$'
            AND schema_name NOT IN ('public', 'cognitedu_master')),
    name varchar(200) NOT NULL,
    active boolean NOT NULL DEFAULT TRUE,
    network_id uuid REFERENCES cognitedu_master.network(id),
    UNIQUE (id, network_id)
);

CREATE TABLE IF NOT EXISTS cognitedu_master.app_user (
    id uuid PRIMARY KEY,
    email varchar(320) NOT NULL UNIQUE
        CHECK (email = lower(btrim(email))),
    password_hash varchar(100) NOT NULL,
    full_name varchar(200) NOT NULL,
    role varchar(32) NOT NULL
        CHECK (role IN ('MASTER_ADMIN', 'GESTOR', 'PROFESSOR', 'ALUNO', 'SECRETARIO')),
    active boolean NOT NULL DEFAULT TRUE,
    network_id uuid REFERENCES cognitedu_master.network(id),
    tenant_id uuid,
    FOREIGN KEY (tenant_id, network_id)
        REFERENCES cognitedu_master.tenant(id, network_id),
    CHECK (
        (role = 'MASTER_ADMIN' AND network_id IS NULL AND tenant_id IS NULL)
        OR (role = 'GESTOR' AND network_id IS NOT NULL AND tenant_id IS NULL)
        OR (role IN ('PROFESSOR', 'ALUNO', 'SECRETARIO') AND tenant_id IS NOT NULL)
    )
);

CREATE TABLE IF NOT EXISTS cognitedu_master.network_dashboard_snapshot (
    network_id uuid PRIMARY KEY REFERENCES cognitedu_master.network(id),
    generated_at timestamptz NOT NULL,
    metrics jsonb NOT NULL
);

REVOKE ALL ON ALL TABLES IN SCHEMA cognitedu_master FROM PUBLIC;
