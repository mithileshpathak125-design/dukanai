ALTER TABLE app_users
    ADD COLUMN phone_normalized VARCHAR(16),
    ADD COLUMN phone_verified_at TIMESTAMPTZ;

WITH cleaned AS (
    SELECT id,
           regexp_replace(phone, '[^0-9+]', '', 'g') AS value
    FROM app_users
    WHERE phone IS NOT NULL AND btrim(phone) <> ''
),
normalized AS (
    SELECT id,
           CASE
               WHEN value ~ '^\+[1-9][0-9]{7,14}$' THEN value
               WHEN value ~ '^[6-9][0-9]{9}$' THEN '+91' || value
               WHEN value ~ '^0[6-9][0-9]{9}$' THEN '+91' || substr(value, 2)
               WHEN value ~ '^91[6-9][0-9]{9}$' THEN '+' || value
               ELSE NULL
           END AS phone
    FROM cleaned
),
ranked AS (
    SELECT id,
           phone,
           count(*) OVER (PARTITION BY phone) AS duplicate_count
    FROM normalized
    WHERE phone IS NOT NULL
)
UPDATE app_users AS users
SET phone_normalized = CASE WHEN ranked.duplicate_count = 1 THEN ranked.phone END
FROM ranked
WHERE users.id = ranked.id;

CREATE UNIQUE INDEX app_users_phone_normalized_unique
    ON app_users (phone_normalized)
    WHERE phone_normalized IS NOT NULL;

CREATE TABLE auth_otp_challenges (
    id UUID PRIMARY KEY,
    phone_normalized VARCHAR(16) NOT NULL,
    user_id UUID REFERENCES app_users(id),
    business_id UUID REFERENCES businesses(id),
    code_hash CHAR(64) NOT NULL,
    attempts SMALLINT NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    CHECK ((user_id IS NULL) = (business_id IS NULL)),
    FOREIGN KEY (business_id, user_id)
        REFERENCES business_memberships (business_id, user_id)
);

CREATE INDEX auth_otp_challenges_phone_created_idx
    ON auth_otp_challenges (phone_normalized, created_at DESC);
