-- Structured address required by Asaas checkout customerData.
-- Apply to existing installations with a migration credential after taking a backup.
BEGIN;

ALTER TABLE cognitedu_master.access_request
    ADD COLUMN IF NOT EXISTS address_number varchar(20),
    ADD COLUMN IF NOT EXISTS complement varchar(120),
    ADD COLUMN IF NOT EXISTS neighborhood varchar(120),
    ADD COLUMN IF NOT EXISTS postal_code varchar(8);

COMMIT;
