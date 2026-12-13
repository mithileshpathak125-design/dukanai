WITH candidates AS (
    SELECT id,
           phone_normalized AS existing_phone,
           CASE
               WHEN cleaned.value ~ '^\+[1-9][0-9]{7,14}$' THEN cleaned.value
               WHEN cleaned.value ~ '^[6-9][0-9]{9}$' THEN '+91' || cleaned.value
               WHEN cleaned.value ~ '^0[6-9][0-9]{9}$' THEN '+91' || substr(cleaned.value, 2)
               WHEN cleaned.value ~ '^91[6-9][0-9]{9}$' THEN '+' || cleaned.value
               WHEN cleaned.value ~ '^00[1-9][0-9]{7,14}$' THEN '+' || substr(cleaned.value, 3)
               ELSE NULL
           END AS normalized_phone
    FROM app_users
    CROSS JOIN LATERAL (
        SELECT regexp_replace(phone, '[^0-9+]', '', 'g') AS value
    ) AS cleaned
),
ranked AS (
    SELECT id,
           COALESCE(normalized_phone, existing_phone) AS phone_candidate,
           count(*) OVER (PARTITION BY COALESCE(normalized_phone, existing_phone)) AS match_count
    FROM candidates
    WHERE COALESCE(normalized_phone, existing_phone) IS NOT NULL
)
UPDATE app_users AS users
SET phone_normalized = ranked.phone_candidate
FROM ranked
WHERE users.id = ranked.id
  AND users.phone_normalized IS NULL
  AND ranked.match_count = 1;

CREATE OR REPLACE FUNCTION normalize_app_user_phone()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    normalized_value TEXT;
BEGIN
    IF NEW.phone IS NULL OR btrim(NEW.phone) = '' THEN
        NEW.phone_normalized := NULL;
        RETURN NEW;
    END IF;

    normalized_value := regexp_replace(NEW.phone, '[^0-9+]', '', 'g');
    IF normalized_value ~ '^00[1-9][0-9]{7,14}$' THEN
        normalized_value := '+' || substr(normalized_value, 3);
    END IF;

    IF normalized_value ~ '^\+[1-9][0-9]{7,14}$' THEN
        NEW.phone_normalized := normalized_value;
    ELSIF normalized_value ~ '^[6-9][0-9]{9}$' THEN
        NEW.phone_normalized := '+91' || normalized_value;
    ELSIF normalized_value ~ '^0[6-9][0-9]{9}$' THEN
        NEW.phone_normalized := '+91' || substr(normalized_value, 2);
    ELSIF normalized_value ~ '^91[6-9][0-9]{9}$' THEN
        NEW.phone_normalized := '+' || normalized_value;
    ELSE
        NEW.phone_normalized := NULL;
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS app_users_normalize_phone_trg ON app_users;

CREATE TRIGGER app_users_normalize_phone_trg
BEFORE INSERT OR UPDATE OF phone ON app_users
FOR EACH ROW
EXECUTE FUNCTION normalize_app_user_phone();
