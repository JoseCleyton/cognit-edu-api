-- Apply to existing installations with a migration credential after taking a backup.
BEGIN;

ALTER TABLE cognitedu_master.access_request
    ADD COLUMN IF NOT EXISTS mercado_pago_preference_id varchar(100),
    ADD COLUMN IF NOT EXISTS mercado_pago_preference_url varchar(1000),
    ADD COLUMN IF NOT EXISTS mercado_pago_sandbox_url varchar(1000),
    ADD COLUMN IF NOT EXISTS mercado_pago_paid_payment_id varchar(100);

CREATE UNIQUE INDEX IF NOT EXISTS uq_access_request_mercado_pago_preference
    ON cognitedu_master.access_request (mercado_pago_preference_id)
    WHERE mercado_pago_preference_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_access_request_mercado_pago_paid_payment
    ON cognitedu_master.access_request (mercado_pago_paid_payment_id)
    WHERE mercado_pago_paid_payment_id IS NOT NULL;

COMMIT;
