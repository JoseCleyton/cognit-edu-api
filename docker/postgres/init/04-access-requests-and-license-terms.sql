-- Run with the migration credential on existing installations after taking a backup.
BEGIN;

CREATE TABLE IF NOT EXISTS cognitedu_master.access_request (
    id uuid PRIMARY KEY,
    license_type varchar(32) NOT NULL
        CHECK (license_type IN ('NETWORK', 'SCHOOL', 'INDIVIDUAL')),
    billing_period varchar(16) NOT NULL
        CHECK (billing_period IN ('MONTHLY', 'ANNUAL')),
    applicant_name varchar(200) NOT NULL,
    email varchar(320) NOT NULL CHECK (email = lower(btrim(email))),
    phone varchar(30) NOT NULL,
    organization_name varchar(200) NOT NULL,
    contact_consent_at timestamptz NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'REQUESTED'
        CHECK (status IN ('REQUESTED', 'PAYMENT_PENDING', 'PAID', 'REJECTED')),
    payment_status varchar(24) NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (payment_status IN ('NOT_STARTED', 'PENDING', 'RECEIVED', 'OVERDUE', 'FAILED', 'REFUNDED')),
    asaas_customer_id varchar(100),
    asaas_subscription_id varchar(100),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    payment_confirmed_at timestamptz
);

CREATE INDEX IF NOT EXISTS idx_access_request_status_created
    ON cognitedu_master.access_request (status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_access_request_email
    ON cognitedu_master.access_request (email, created_at DESC);

ALTER TABLE cognitedu_master.license
    ADD COLUMN IF NOT EXISTS expires_on date,
    ADD COLUMN IF NOT EXISTS manually_granted boolean NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN IF NOT EXISTS updated_by uuid REFERENCES cognitedu_master.app_user(id);

CREATE TABLE IF NOT EXISTS cognitedu_master.license_audit (
    id uuid PRIMARY KEY,
    license_id uuid NOT NULL REFERENCES cognitedu_master.license(id),
    actor_user_id uuid NOT NULL REFERENCES cognitedu_master.app_user(id),
    action varchar(32) NOT NULL CHECK (action IN ('ACTIVATED', 'EXTENDED', 'SUSPENDED', 'REACTIVATED', 'CANCELLED')),
    previous_type varchar(32),
    new_type varchar(32),
    previous_status varchar(32) NOT NULL,
    new_status varchar(32) NOT NULL,
    previous_expires_on date,
    new_expires_on date,
    reason varchar(500) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_license_audit_license_created
    ON cognitedu_master.license_audit (license_id, created_at DESC);

REVOKE ALL ON cognitedu_master.access_request, cognitedu_master.license_audit FROM PUBLIC;

COMMIT;
