-- Apply to existing installations with a migration credential after taking a backup.
BEGIN;

ALTER TABLE cognitedu_master.tenant
    ALTER COLUMN network_id DROP NOT NULL;

ALTER TABLE cognitedu_master.app_user
    ALTER COLUMN network_id DROP NOT NULL;

ALTER TABLE cognitedu_master.app_user
    DROP CONSTRAINT IF EXISTS app_user_check;

ALTER TABLE cognitedu_master.app_user
    ADD CONSTRAINT app_user_scope_check CHECK (
        (role = 'MASTER_ADMIN' AND network_id IS NULL AND tenant_id IS NULL)
        OR (role = 'GESTOR' AND network_id IS NOT NULL AND tenant_id IS NULL)
        OR (role IN ('PROFESSOR', 'ALUNO', 'SECRETARIO') AND tenant_id IS NOT NULL)
    );

ALTER TABLE cognitedu_master.access_request
    ADD COLUMN IF NOT EXISTS address varchar(500),
    ADD COLUMN IF NOT EXISTS occupation varchar(120),
    ADD COLUMN IF NOT EXISTS tax_id varchar(18),
    ADD COLUMN IF NOT EXISTS asaas_checkout_id varchar(100),
    ADD COLUMN IF NOT EXISTS asaas_checkout_url varchar(500),
    ADD COLUMN IF NOT EXISTS asaas_authorization_id varchar(100),
    ADD COLUMN IF NOT EXISTS asaas_qr_code_image text,
    ADD COLUMN IF NOT EXISTS asaas_qr_code_payload text,
    ADD COLUMN IF NOT EXISTS asaas_qr_code_expires_at timestamptz,
    ADD COLUMN IF NOT EXISTS payment_method varchar(24),
    ADD COLUMN IF NOT EXISTS price_cents bigint,
    ADD COLUMN IF NOT EXISTS provisioned_user_id uuid REFERENCES cognitedu_master.app_user(id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_access_request_asaas_checkout
    ON cognitedu_master.access_request (asaas_checkout_id)
    WHERE asaas_checkout_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_access_request_asaas_authorization
    ON cognitedu_master.access_request (asaas_authorization_id)
    WHERE asaas_authorization_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS cognitedu_master.asaas_webhook_event (
    event_id varchar(100) PRIMARY KEY,
    event_type varchar(100) NOT NULL,
    checkout_id varchar(100),
    received_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS cognitedu_master.password_setup_token (
    token_hash varchar(64) PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES cognitedu_master.app_user(id),
    expires_at timestamptz NOT NULL,
    used_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_password_setup_token_user
    ON cognitedu_master.password_setup_token (user_id, expires_at DESC);

REVOKE ALL ON cognitedu_master.asaas_webhook_event, cognitedu_master.password_setup_token FROM PUBLIC;

COMMIT;
