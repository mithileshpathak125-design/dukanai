package com.dukaanai.security;

import com.dukaanai.common.PhoneNumberNormalizer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PhoneOtpService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final JdbcClient jdbcClient;
    private final SmsOtpSender smsOtpSender;
    private final SessionService sessionService;
    private final PasswordEncoder passwordEncoder;

    public PhoneOtpService(
            JdbcClient jdbcClient,
            SmsOtpSender smsOtpSender,
            SessionService sessionService,
            PasswordEncoder passwordEncoder) {
        this.jdbcClient = jdbcClient;
        this.smsOtpSender = smsOtpSender;
        this.sessionService = sessionService;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public void requestCode(String phone, UUID businessId) {
        requestCode(phone, businessId, "LOGIN");
    }

    @Transactional
    public void requestPasswordResetCode(String phone, UUID businessId) {
        requestCode(phone, businessId, "PASSWORD_RESET");
    }

    private void requestCode(String phone, UUID businessId, String challengeType) {
        if (!smsOtpSender.isConfigured()) {
            throw new OtpDeliveryUnavailableException();
        }

        String normalizedPhone = PhoneNumberNormalizer.normalizeLogin(phone);
        jdbcClient.sql("""
                        DELETE FROM auth_otp_challenges
                        WHERE expires_at < now() - interval '1 day'
                        """)
                .update();
        boolean recentlyRequested = jdbcClient.sql("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM auth_otp_challenges
                            WHERE phone_normalized = :phone
                              AND created_at > now() - interval '60 seconds'
                        )
                        """)
                .param("phone", normalizedPhone)
                .query(Boolean.class)
                .single();
        if (recentlyRequested) {
            throw new OtpRateLimitException();
        }

        Optional<OtpRecipient> recipient = jdbcClient.sql("""
                        SELECT u.id AS user_id, m.business_id
                        FROM app_users u
                        JOIN business_memberships m ON m.user_id = u.id
                        JOIN businesses b ON b.id = m.business_id
                        WHERE u.phone_normalized = :phone
                          AND u.status = 'active'
                          AND m.revoked_at IS NULL
                          AND b.archived_at IS NULL
                          AND (CAST(:businessId AS UUID) IS NULL OR m.business_id = :businessId)
                        ORDER BY m.created_at
                        LIMIT 1
                        """)
                .param("phone", normalizedPhone)
                .param("businessId", businessId)
                .query((resultSet, rowNumber) -> new OtpRecipient(
                        resultSet.getObject("user_id", UUID.class),
                        resultSet.getObject("business_id", UUID.class)))
                .optional();

        UUID challengeId = UUID.randomUUID();
        String code = smsOtpSender.fixedDevelopmentCode()
                .orElseGet(() -> String.format("%06d", SECURE_RANDOM.nextInt(1_000_000)));
        OffsetDateTime expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5);
        if (recipient.isPresent()) {
            OtpRecipient otpRecipient = recipient.get();
            jdbcClient.sql("""
                            INSERT INTO auth_otp_challenges (
                                id, phone_normalized, user_id, business_id, code_hash, expires_at, challenge_type
                            ) VALUES (
                                :id, :phone, :userId, :businessId, :codeHash, :expiresAt, :challengeType
                            )
                            """)
                    .param("id", challengeId)
                    .param("phone", normalizedPhone)
                    .param("userId", otpRecipient.userId())
                    .param("businessId", otpRecipient.businessId())
                    .param("codeHash", hash(challengeId, code))
                    .param("expiresAt", expiresAt)
                    .param("challengeType", challengeType)
                    .update();
        } else {
            jdbcClient.sql("""
                            INSERT INTO auth_otp_challenges (
                                id, phone_normalized, code_hash, expires_at, challenge_type
                            ) VALUES (
                                :id, :phone, :codeHash, :expiresAt, :challengeType
                            )
                            """)
                    .param("id", challengeId)
                    .param("phone", normalizedPhone)
                    .param("codeHash", hash(challengeId, code))
                    .param("expiresAt", expiresAt)
                    .param("challengeType", challengeType)
                    .update();
        }

        recipient.ifPresent(ignored -> smsOtpSender.sendOtp(normalizedPhone, code));
    }

    @Transactional(noRollbackFor = InvalidOtpException.class)
    public SessionService.LoginResult verifyCode(String phone, String code, UUID businessId) {
        String normalizedPhone = PhoneNumberNormalizer.normalizeLogin(phone);
        Optional<OtpChallenge> challenge = jdbcClient.sql("""
                        SELECT id, user_id, business_id, code_hash, attempts
                        FROM auth_otp_challenges
                        WHERE phone_normalized = :phone
                          AND challenge_type = 'LOGIN'
                          AND consumed_at IS NULL
                          AND expires_at > now()
                          AND (CAST(:businessId AS UUID) IS NULL OR business_id = :businessId)
                        ORDER BY created_at DESC
                        LIMIT 1
                        FOR UPDATE
                        """)
                .param("phone", normalizedPhone)
                .param("businessId", businessId)
                .query((resultSet, rowNumber) -> new OtpChallenge(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getObject("user_id", UUID.class),
                        resultSet.getObject("business_id", UUID.class),
                        resultSet.getString("code_hash"),
                        resultSet.getInt("attempts")))
                .optional();

        if (challenge.isEmpty()
                || challenge.get().userId() == null
                || challenge.get().attempts() >= 5) {
            throw new InvalidOtpException();
        }

        OtpChallenge activeChallenge = challenge.get();
        if (!MessageDigest.isEqual(
                activeChallenge.codeHash().getBytes(StandardCharsets.US_ASCII),
                hash(activeChallenge.id(), code).getBytes(StandardCharsets.US_ASCII))) {
            jdbcClient.sql("""
                            UPDATE auth_otp_challenges
                            SET attempts = attempts + 1
                            WHERE id = :id
                            """)
                    .param("id", activeChallenge.id())
                    .update();
            throw new InvalidOtpException();
        }

        jdbcClient.sql("""
                        UPDATE auth_otp_challenges
                        SET consumed_at = now()
                        WHERE id = :id AND consumed_at IS NULL
                        """)
                .param("id", activeChallenge.id())
                .update();
        jdbcClient.sql("""
                        UPDATE app_users
                        SET phone_verified_at = COALESCE(phone_verified_at, now())
                        WHERE id = :userId
                        """)
                .param("userId", activeChallenge.userId())
                .update();
        return sessionService.createSessionFor(activeChallenge.userId(), activeChallenge.businessId());
    }

    @Transactional(noRollbackFor = InvalidOtpException.class)
    public void resetPassword(String phone, String code, String newPassword, UUID businessId) {
        String normalizedPhone = PhoneNumberNormalizer.normalizeLogin(phone);
        Optional<OtpChallenge> challenge = jdbcClient.sql("""
                        SELECT id, user_id, business_id, code_hash, attempts
                        FROM auth_otp_challenges
                        WHERE phone_normalized = :phone
                          AND challenge_type = 'PASSWORD_RESET'
                          AND consumed_at IS NULL
                          AND expires_at > now()
                          AND (CAST(:businessId AS UUID) IS NULL OR business_id = :businessId)
                        ORDER BY created_at DESC
                        LIMIT 1
                        FOR UPDATE
                        """)
                .param("phone", normalizedPhone)
                .param("businessId", businessId)
                .query((resultSet, rowNumber) -> new OtpChallenge(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getObject("user_id", UUID.class),
                        resultSet.getObject("business_id", UUID.class),
                        resultSet.getString("code_hash"),
                        resultSet.getInt("attempts")))
                .optional();

        if (challenge.isEmpty()
                || challenge.get().userId() == null
                || challenge.get().attempts() >= 5) {
            throw new InvalidOtpException();
        }

        OtpChallenge activeChallenge = challenge.get();
        if (!MessageDigest.isEqual(
                activeChallenge.codeHash().getBytes(StandardCharsets.US_ASCII),
                hash(activeChallenge.id(), code).getBytes(StandardCharsets.US_ASCII))) {
            jdbcClient.sql("""
                            UPDATE auth_otp_challenges
                            SET attempts = attempts + 1
                            WHERE id = :id
                            """)
                    .param("id", activeChallenge.id())
                    .update();
            throw new InvalidOtpException();
        }

        jdbcClient.sql("""
                        UPDATE auth_otp_challenges
                        SET consumed_at = now()
                        WHERE user_id = :userId
                          AND challenge_type = 'PASSWORD_RESET'
                          AND consumed_at IS NULL
                        """)
                .param("userId", activeChallenge.userId())
                .update();
        jdbcClient.sql("""
                        UPDATE app_users
                        SET password_hash = :passwordHash,
                            phone_verified_at = COALESCE(phone_verified_at, now())
                        WHERE id = :userId AND status = 'active'
                        """)
                .param("passwordHash", passwordEncoder.encode(newPassword))
                .param("userId", activeChallenge.userId())
                .update();
        jdbcClient.sql("""
                        UPDATE auth_sessions
                        SET revoked_at = now()
                        WHERE user_id = :userId AND revoked_at IS NULL
                        """)
                .param("userId", activeChallenge.userId())
                .update();
    }

    private String hash(UUID challengeId, String code) {
        try {
            String value = challengeId + ":" + code;
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private record OtpRecipient(UUID userId, UUID businessId) {
    }

    private record OtpChallenge(UUID id, UUID userId, UUID businessId, String codeHash, int attempts) {
    }
}
