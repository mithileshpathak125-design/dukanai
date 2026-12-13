package com.dukaanai.business.api.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record BusinessRegistrationRequest(
        @NotBlank @Size(max = 200) String legalName,
        @Size(max = 200) String tradeName,
        @NotBlank @Size(max = 80) String businessType,
        @Email @Size(max = 320) String businessEmail,
        @NotBlank @Size(max = 32) String phone,
        @Size(max = 200) String addressLine1,
        @Size(max = 200) String addressLine2,
        @Size(max = 100) String city,
        @Size(max = 10) String stateCode,
        @Size(max = 20) String postalCode,
        @Pattern(regexp = "[A-Za-z]{2}") String countryCode,
        @Pattern(regexp = "[A-Za-z]{3}") String currencyCode,
        @Size(max = 64) String timeZone,
        GstRegistrationStatus gstRegistrationStatus,
        @Pattern(regexp = "(?i)[0-9A-Z]{15}") String gstin,
        @Min(1) @Max(12) Integer financialYearStartMonth,
        @Min(1) @Max(31) Integer financialYearStartDay,
        @Size(max = 20) String invoiceNumberPrefix,
        @NotBlank @Size(max = 160) String ownerFullName,
        @NotBlank @Email @Size(max = 320) String ownerEmail,
        @NotBlank @Size(min = 12, max = 256) String ownerPassword) {

    @AssertTrue(message = "GSTIN is required when GST registration status is registered or composition.")
    public boolean isGstinProvidedWhenRequired() {
        return gstRegistrationStatus != GstRegistrationStatus.REGISTERED
                && gstRegistrationStatus != GstRegistrationStatus.COMPOSITION
                || (gstin != null && !gstin.isBlank());
    }

    @AssertTrue(message = "Financial year start date must be a valid calendar date.")
    public boolean isFinancialYearStartDateValid() {
        if (financialYearStartMonth == null || financialYearStartDay == null) {
            return true;
        }
        try {
            java.time.LocalDate.of(2024, financialYearStartMonth, financialYearStartDay);
            return true;
        } catch (java.time.DateTimeException exception) {
            return false;
        }
    }

    @Override
    public String toString() {
        return "BusinessRegistrationRequest[legalName=" + legalName
                + ", businessType=" + businessType
                + ", ownerEmail=" + ownerEmail
                + ", ownerPassword=[REDACTED]]";
    }

    public enum GstRegistrationStatus {
        NOT_REGISTERED,
        REGISTERED,
        COMPOSITION,
        UNVERIFIED
    }
}
