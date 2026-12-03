-- Also run this script explicitly for existing databases with a migration credential.
BEGIN;

CREATE TABLE IF NOT EXISTS cognitedu_master.schema_migration (
    version varchar(100) PRIMARY KEY,
    applied_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS cognitedu_master.license (
    id uuid PRIMARY KEY,
    license_type varchar(32),
    status varchar(32) NOT NULL,
    network_id uuid REFERENCES cognitedu_master.network(id),
    tenant_id uuid REFERENCES cognitedu_master.tenant(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK (license_type IS NULL OR license_type IN ('NETWORK', 'SCHOOL', 'INDIVIDUAL')),
    CHECK (status IN ('PROVISIONAL', 'ACTIVE', 'SUSPENDED', 'CANCELLED')),
    CHECK (
        (status IN ('PROVISIONAL', 'CANCELLED') AND license_type IS NULL
            AND network_id IS NOT NULL AND tenant_id IS NULL)
        OR (license_type IS NOT NULL AND license_type = 'NETWORK' AND network_id IS NOT NULL AND tenant_id IS NULL)
        OR (license_type IS NOT NULL AND license_type IN ('SCHOOL', 'INDIVIDUAL')
            AND tenant_id IS NOT NULL AND network_id IS NULL)
    ),
    CHECK (status IN ('PROVISIONAL', 'CANCELLED') OR license_type IS NOT NULL)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_license_live_network
    ON cognitedu_master.license (network_id)
    WHERE network_id IS NOT NULL AND status <> 'CANCELLED';

CREATE UNIQUE INDEX IF NOT EXISTS uq_license_live_tenant
    ON cognitedu_master.license (tenant_id)
    WHERE tenant_id IS NOT NULL AND status <> 'CANCELLED';

-- Existing networks are provisionally covered without guessing their eventual license type.
WITH migration AS (
    INSERT INTO cognitedu_master.schema_migration (version)
    VALUES ('03-license-foundation')
    ON CONFLICT (version) DO NOTHING
    RETURNING version
)
INSERT INTO cognitedu_master.license (id, status, network_id)
SELECT gen_random_uuid(), 'PROVISIONAL', network.id
FROM cognitedu_master.network network
CROSS JOIN migration;

REVOKE ALL ON cognitedu_master.schema_migration, cognitedu_master.license FROM PUBLIC;

COMMIT;
