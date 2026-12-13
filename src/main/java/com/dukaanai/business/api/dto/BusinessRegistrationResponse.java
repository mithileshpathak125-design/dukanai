package com.dukaanai.business.api.dto;

import java.time.Instant;
import java.util.UUID;

public record BusinessRegistrationResponse(
        UUID businessId,
        UUID ownerUserId,
        UUID defaultBranchId,
        String legalName,
        String tradeName,
        String ownerEmail,
        Instant createdAt) {
}
