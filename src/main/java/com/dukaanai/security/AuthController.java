package com.dukaanai.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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

    public AuthController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @PostMapping("/login")
    public SessionResponse login(@Valid @RequestBody LoginRequest request) {
        SessionService.LoginResult result = sessionService.login(
                request.email(), request.password(), request.businessId());
        return new SessionResponse(
                "Bearer",
                result.accessToken(),
                result.expiresAt(),
                result.userId(),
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

    public record SessionResponse(
            String tokenType,
            String accessToken,
            Instant expiresAt,
            UUID userId,
            UUID businessId,
            String role) {
    }
}
