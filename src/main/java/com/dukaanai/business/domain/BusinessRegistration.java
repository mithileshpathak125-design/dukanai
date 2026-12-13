package com.dukaanai.business.domain;

public record BusinessRegistration(
        String legalName,
        String tradeName,
        String businessType,
        String email,
        String phone,
        String addressLine1,
        String addressLine2,
        String city,
        String stateCode,
        String postalCode,
        String countryCode,
        String currencyCode,
        String timeZone,
        String gstRegistrationStatus,
        String gstin,
        int financialYearStartMonth,
        int financialYearStartDay,
        String invoiceNumberPrefix,
        String ownerFullName,
        String ownerEmail,
        String passwordHash) {

    @Override
    public String toString() {
        return "BusinessRegistration[legalName=" + legalName
                + ", businessType=" + businessType
                + ", ownerEmail=" + ownerEmail
                + ", passwordHash=[REDACTED]]";
    }
}
