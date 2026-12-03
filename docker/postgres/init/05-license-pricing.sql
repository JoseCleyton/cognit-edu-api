-- Run with the migration credential on existing installations after taking a backup.
BEGIN;

CREATE TABLE IF NOT EXISTS cognitedu_master.license_pricing (
    id smallint PRIMARY KEY CHECK (id = 1),
    monthly_price_cents bigint NOT NULL CHECK (monthly_price_cents BETWEEN 1 AND 9999999999),
    annual_price_cents bigint NOT NULL CHECK (annual_price_cents BETWEEN 1 AND 9999999999),
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid REFERENCES cognitedu_master.app_user(id)
);

INSERT INTO cognitedu_master.license_pricing
    (id, monthly_price_cents, annual_price_cents)
VALUES (1, 5000, 50000)
ON CONFLICT (id) DO NOTHING;

REVOKE ALL ON cognitedu_master.license_pricing FROM PUBLIC;

COMMIT;
