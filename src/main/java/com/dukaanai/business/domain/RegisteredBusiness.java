package com.dukaanai.business.domain;

import java.time.Instant;
import java.util.UUID;

public record RegisteredBusiness(
        UUID businessId,
        UUID ownerUserId,
        UUID defaultBranchId,
        String legalName,
        String tradeName,
        Instant createdAt) {
}
