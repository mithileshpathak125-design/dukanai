package com.dukaanai.security;

import java.util.UUID;

public record AuthenticatedBusinessUser(UUID userId, UUID businessId, String role) {
}
