package com.dukaanai.security;

import com.dukaanai.common.PhoneNumberNormalizer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService {

    private static final Duration SESSION_DURATION = Duration.ofHours(12);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final JdbcClient jdbcClient;
    private final PasswordEncoder passwordEncoder;

    public SessionService(JdbcClient jdbcClient, PasswordEncoder passwordEncoder) {
        this.jdbcClient = jdbcClient;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public LoginResult login(String email, String password, UUID businessId) {
        Optional<LoginCandidate> candidate = jdbcClient.sql("""
                        SELECT u.id AS user_id, u.full_name, u.password_hash, m.business_id, m.role
                        FROM app_users u
                        JOIN business_memberships m ON m.user_id = u.id
                        JOIN businesses b ON b.id = m.business_id
                        WHERE u.email_normalized = :email
                          AND u.status = 'active'
                          AND m.revoked_at IS NULL
                          AND b.archived_at IS NULL
                          AND (CAST(:businessId AS UUID) IS NULL OR m.business_id = :businessId)
                        ORDER BY m.created_at
                        LIMIT 1
                        """)
                .param("email", email.trim().toLowerCase(java.util.Locale.ROOT))
                .param("businessId", businessId)
                .query((resultSet, rowNumber) -> new LoginCandidate(
                        resultSet.getObject("user_id", UUID.class),
                        resultSet.getString("full_name"),
                        resultSet.getString("password_hash"),
                        resultSet.getObject("business_id", UUID.class),
                        resultSet.getString("role")))
                .optional();

        return authenticate(candidate, password);
    }

    @Transactional
    public LoginResult loginByPhone(String phone, String password, UUID businessId) {
        String normalizedPhone = PhoneNumberNormalizer.normalizeLogin(phone);
        Optional<LoginCandidate> candidate = jdbcClient.sql("""
                        SELECT u.id AS user_id, u.full_name, u.password_hash, m.business_id, m.role
                        FROM app_users u
                        JOIN business_memberships m ON m.user_id = u.id
                        JOIN businesses b ON b.id = m.business_id
                        WHERE u.phone_normalized = :phone
                          AND u.phone_verified_at IS NOT NULL
                          AND u.status = 'active'
                          AND m.revoked_at IS NULL
                          AND b.archived_at IS NULL
                          AND (CAST(:businessId AS UUID) IS NULL OR m.business_id = :businessId)
                        ORDER BY m.created_at
                        LIMIT 1
                        """)
                .param("phone", normalizedPhone)
                .param("businessId", businessId)
                .query((resultSet, rowNumber) -> new LoginCandidate(
                        resultSet.getObject("user_id", UUID.class),
                        resultSet.getString("full_name"),
                        resultSet.getString("password_hash"),
                        resultSet.getObject("business_id", UUID.class),
                        resultSet.getString("role")))
                .optional();

        return authenticate(candidate, password);
    }

    @Transactional
    public LoginResult createSessionFor(UUID userId, UUID businessId) {
        LoginCandidate candidate = jdbcClient.sql("""
                        SELECT u.id AS user_id, u.full_name, u.password_hash, m.business_id, m.role
                        FROM app_users u
                        JOIN business_memberships m ON m.user_id = u.id
                        JOIN businesses b ON b.id = m.business_id
                        WHERE u.id = :userId
                          AND m.business_id = :businessId
                          AND u.status = 'active'
                          AND m.revoked_at IS NULL
                          AND b.archived_at IS NULL
                        """)
                .param("userId", userId)
                .param("businessId", businessId)
                .query((resultSet, rowNumber) -> new LoginCandidate(
                        resultSet.getObject("user_id", UUID.class),
                        resultSet.getString("full_name"),
                        resultSet.getString("password_hash"),
                        resultSet.getObject("business_id", UUID.class),
                        resultSet.getString("role")))
                .optional()
                .orElseThrow(InvalidCredentialsException::new);
        return createSession(candidate);
    }

    private LoginResult authenticate(Optional<LoginCandidate> candidate, String password) {
        if (candidate.isEmpty() || !passwordEncoder.matches(password, candidate.get().passwordHash())) {
            throw new InvalidCredentialsException();
        }
        return createSession(candidate.get());
    }

    private LoginResult createSession(LoginCandidate user) {
        byte[] rawToken = new byte[32];
        SECURE_RANDOM.nextBytes(rawToken);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(rawToken);
        String tokenHash = sha256(token);
        Instant expiresAt = Instant.now().plus(SESSION_DURATION);

        jdbcClient.sql("""
                        INSERT INTO auth_sessions (user_id, business_id, token_hash, expires_at)
                        VALUES (:userId, :businessId, :tokenHash, :expiresAt)
                        """)
                .param("userId", user.userId())
                .param("businessId", user.businessId())
                .param("tokenHash", tokenHash)
                .param("expiresAt", OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC))
                .update();

        return new LoginResult(
                token,
                expiresAt,
                user.userId(),
                user.fullName(),
                user.businessId(),
                user.role());
    }

    public Optional<AuthenticatedBusinessUser> authenticate(String token) {
        if (token.isBlank() || token.length() > 256) {
            return Optional.empty();
        }
        return jdbcClient.sql("""
                        SELECT s.user_id, s.business_id, m.role
                        FROM auth_sessions s
                        JOIN app_users u ON u.id = s.user_id
                        JOIN business_memberships m
                          ON m.user_id = s.user_id AND m.business_id = s.business_id
                        WHERE s.token_hash = :tokenHash
                          AND s.expires_at > now()
                          AND s.revoked_at IS NULL
                          AND u.status = 'active'
                          AND m.revoked_at IS NULL
                        """)
                .param("tokenHash", sha256(token))
                .query((resultSet, rowNumber) -> new AuthenticatedBusinessUser(
                        resultSet.getObject("user_id", UUID.class),
                        resultSet.getObject("business_id", UUID.class),
                        resultSet.getString("role")))
                .optional();
    }

    @Transactional
    public void logout(String token) {
        if (!token.isBlank()) {
            jdbcClient.sql("""
                            UPDATE auth_sessions
                            SET revoked_at = now()
                            WHERE token_hash = :tokenHash AND revoked_at IS NULL
                            """)
                    .param("tokenHash", sha256(token))
                    .update();
        }
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private record LoginCandidate(UUID userId, String fullName, String passwordHash, UUID businessId, String role) {
    }

    public record LoginResult(
            String accessToken,
            Instant expiresAt,
            UUID userId,
            String fullName,
            UUID businessId,
            String role) {
    }
}
