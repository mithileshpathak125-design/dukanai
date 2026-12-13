package com.dukaanai.common;

public final class PhoneNumberNormalizer {

    private PhoneNumberNormalizer() {
    }

    public static String normalize(String value, String countryCode) {
        if (value == null || value.isBlank()) {
            throw new InvalidPhoneNumberException();
        }

        String phone = value.trim().replaceAll("[\\s().-]", "");
        if (phone.startsWith("00")) {
            phone = "+" + phone.substring(2);
        }
        if (!phone.startsWith("+")) {
            if (!"IN".equalsIgnoreCase(countryCode == null ? "IN" : countryCode.trim())) {
                throw new InvalidPhoneNumberException();
            }
            if (phone.matches("0?[6-9][0-9]{9}")) {
                phone = "+91" + (phone.startsWith("0") ? phone.substring(1) : phone);
            } else if (phone.matches("91[6-9][0-9]{9}")) {
                phone = "+" + phone;
            } else {
                throw new InvalidPhoneNumberException();
            }
        }

        if (!phone.matches("\\+[1-9][0-9]{7,14}")) {
            throw new InvalidPhoneNumberException();
        }
        return phone;
    }

    public static String normalizeLogin(String value) {
        return normalize(value, "IN");
    }
}
