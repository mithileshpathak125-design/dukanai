package com.dukaanai.business.application;

import com.dukaanai.business.api.dto.BusinessRegistrationRequest;
import com.dukaanai.business.api.dto.BusinessRegistrationRequest.GstRegistrationStatus;
import com.dukaanai.business.api.dto.BusinessRegistrationResponse;
import com.dukaanai.business.domain.BusinessRegistration;
import com.dukaanai.business.domain.RegisteredBusiness;
import com.dukaanai.business.infrastructure.BusinessRegistrationRepository;
import com.dukaanai.common.PhoneNumberNormalizer;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusinessRegistrationService {

    private static final String DEFAULT_TIME_ZONE = "Asia/Kolkata";

    private final BusinessRegistrationRepository repository;
    private final PasswordEncoder passwordEncoder;

    public BusinessRegistrationService(
            BusinessRegistrationRepository repository,
            PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public BusinessRegistrationResponse register(BusinessRegistrationRequest request) {
        String timeZone = normalizeTimeZone(request.timeZone());
        String ownerEmail = request.ownerEmail().trim().toLowerCase(Locale.ROOT);
        String phone = PhoneNumberNormalizer.normalize(request.phone(), request.countryCode());
        String gstin = normalizeOptional(request.gstin());
        String businessEmail = normalizeOptional(request.businessEmail());

        BusinessRegistration registration = new BusinessRegistration(
                normalizeRequired(request.legalName()),
                normalizeOptional(request.tradeName()),
                normalizeRequired(request.businessType()),
                businessEmail == null ? ownerEmail : businessEmail.toLowerCase(Locale.ROOT),
                phone,
                normalizeOptional(request.addressLine1()),
                normalizeOptional(request.addressLine2()),
                normalizeOptional(request.city()),
                normalizeOptional(request.stateCode()),
                normalizeOptional(request.postalCode()),
                normalizeCode(request.countryCode(), "IN"),
                normalizeCode(request.currencyCode(), "INR"),
                timeZone,
                toDatabaseGstStatus(request.gstRegistrationStatus()),
                gstin == null ? null : gstin.toUpperCase(Locale.ROOT),
                valueOrDefault(request.financialYearStartMonth(), 4),
                valueOrDefault(request.financialYearStartDay(), 1),
                normalizeOptional(request.invoiceNumberPrefix()),
                normalizeRequired(request.ownerFullName()),
                ownerEmail,
                passwordEncoder.encode(request.ownerPassword()));

        RegisteredBusiness registered = repository.register(registration);
        return new BusinessRegistrationResponse(
                registered.businessId(),
                registered.ownerUserId(),
                registered.defaultBranchId(),
                registered.legalName(),
                registered.tradeName(),
                ownerEmail,
                registered.createdAt());
    }

    private String normalizeTimeZone(String value) {
        String timeZone = value == null || value.isBlank() ? DEFAULT_TIME_ZONE : value.trim();
        try {
            return ZoneId.of(timeZone).getId();
        } catch (DateTimeException exception) {
            throw new InvalidBusinessRegistrationException("timeZone must be a valid IANA time zone.");
        }
    }

    private String toDatabaseGstStatus(GstRegistrationStatus status) {
        GstRegistrationStatus resolved = status == null ? GstRegistrationStatus.NOT_REGISTERED : status;
        return resolved.name().toLowerCase(Locale.ROOT);
    }

    private String normalizeRequired(String value) {
        return value.trim();
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String normalizeCode(String value, String defaultValue) {
        String code = value == null || value.isBlank() ? defaultValue : value.trim();
        return code.toUpperCase(Locale.ROOT);
    }

    private int valueOrDefault(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }
}
