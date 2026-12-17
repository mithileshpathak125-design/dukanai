ALTER TABLE auth_otp_challenges
    ADD COLUMN challenge_type VARCHAR(24) NOT NULL DEFAULT 'LOGIN',
    ADD CONSTRAINT auth_otp_challenges_type_check
        CHECK (challenge_type IN ('LOGIN', 'PASSWORD_RESET'));

CREATE INDEX auth_otp_challenges_type_created_idx
    ON auth_otp_challenges (phone_normalized, challenge_type, created_at DESC);
