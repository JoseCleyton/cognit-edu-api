-- Apply to existing installations with a migration credential after taking a backup.
BEGIN;

ALTER TABLE cognitedu_master.access_request
    ADD COLUMN IF NOT EXISTS mercado_pago_attempt_id uuid,
    ADD COLUMN IF NOT EXISTS mercado_pago_checkout_id varchar(100),
    ADD COLUMN IF NOT EXISTS mercado_pago_checkout_url varchar(1000),
    ADD COLUMN IF NOT EXISTS mercado_pago_qr_code_image text,
    ADD COLUMN IF NOT EXISTS mercado_pago_qr_code_payload text,
    ADD COLUMN IF NOT EXISTS mercado_pago_qr_code_expires_at timestamptz;

CREATE UNIQUE INDEX IF NOT EXISTS uq_access_request_mercado_pago_checkout
    ON cognitedu_master.access_request (mercado_pago_checkout_id)
    WHERE mercado_pago_checkout_id IS NOT NULL;

COMMIT;
