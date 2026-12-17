package com.dukaanai.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final SessionService sessionService;
    private final PhoneOtpService phoneOtpService;

    public AuthController(SessionService sessionService, PhoneOtpService phoneOtpService) {
        this.sessionService = sessionService;
        this.phoneOtpService = phoneOtpService;
    }

    @PostMapping("/login")
    public SessionResponse login(@Valid @RequestBody LoginRequest request) {
        return sessionResponse(sessionService.login(
                request.email(), request.password(), request.businessId()));
    }

    @PostMapping("/phone/login")
    public SessionResponse phoneLogin(@Valid @RequestBody PhoneLoginRequest request) {
        return sessionResponse(sessionService.loginByPhone(
                request.phone(), request.password(), request.businessId()));
    }

    @PostMapping("/otp/request")
    public ResponseEntity<OtpRequestResponse> requestOtp(@Valid @RequestBody OtpRequest request) {
        phoneOtpService.requestCode(request.phone(), request.businessId());
        return ResponseEntity.accepted().body(new OtpRequestResponse(
                "If an account exists for that phone, a verification code has been sent."));
    }

    @PostMapping("/password/reset/request")
    public ResponseEntity<OtpRequestResponse> requestPasswordReset(
            @Valid @RequestBody OtpRequest request) {
        phoneOtpService.requestPasswordResetCode(request.phone(), request.businessId());
        return ResponseEntity.accepted().body(new OtpRequestResponse(
                "If an account exists for that phone, a verification code has been sent."));
    }

    @PostMapping("/password/reset")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody PasswordResetRequest request) {
        phoneOtpService.resetPassword(
                request.phone(), request.code(), request.newPassword(), request.businessId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/otp/verify")
    public SessionResponse verifyOtp(@Valid @RequestBody OtpVerifyRequest request) {
        return sessionResponse(phoneOtpService.verifyCode(
                request.phone(), request.code(), request.businessId()));
    }

    private SessionResponse sessionResponse(SessionService.LoginResult result) {
        return new SessionResponse(
                "Bearer",
                result.accessToken(),
                result.expiresAt(),
                result.userId(),
                result.fullName(),
                result.businessId(),
                result.role());
    }

    @PostMapping("/logout")
    public void logout(
            @RequestHeader(name = "Authorization", required = false) String authorization,
            @AuthenticationPrincipal AuthenticatedBusinessUser user) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        sessionService.logout(authorization.substring("Bearer ".length()).trim());
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Size(max = 256) String password,
            UUID businessId) {

        @Override
        public String toString() {
            return "LoginRequest[email=" + email + ", password=[REDACTED], businessId=" + businessId + "]";
        }
    }

    public record PhoneLoginRequest(
            @NotBlank @Size(max = 32) String phone,
            @NotBlank @Size(max = 256) String password,
            UUID businessId) {

        @Override
        public String toString() {
            return "PhoneLoginRequest[phone=" + phone + ", password=[REDACTED], businessId=" + businessId + "]";
        }
    }

    public record OtpRequest(@NotBlank @Size(max = 32) String phone, UUID businessId) {
    }

    public record OtpVerifyRequest(
            @NotBlank @Size(max = 32) String phone,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = "[0-9]{6}") String code,
            UUID businessId) {

        @Override
        public String toString() {
            return "OtpVerifyRequest[phone=" + phone + ", code=[REDACTED], businessId=" + businessId + "]";
        }
    }

    public record PasswordResetRequest(
            @NotBlank @Size(max = 32) String phone,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = "[0-9]{6}") String code,
            @NotBlank @Size(min = 12, max = 256) String newPassword,
            UUID businessId) {

        @Override
        public String toString() {
            return "PasswordResetRequest[phone=" + phone + ", code=[REDACTED], newPassword=[REDACTED], businessId="
                    + businessId + "]";
        }
    }

    public record OtpRequestResponse(String message) {
    }

    public record SessionResponse(
            String tokenType,
            String accessToken,
            Instant expiresAt,
            UUID userId,
            String fullName,
            UUID businessId,
            String role) {
    }
}
