-- Apply to existing installations with a migration credential after taking a backup.
BEGIN;

ALTER TABLE cognitedu_master.access_request
    ADD COLUMN IF NOT EXISTS browser_activation_token_hash varchar(64);

COMMIT;
