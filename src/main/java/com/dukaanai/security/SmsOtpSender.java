package com.dukaanai.security;

import java.util.Optional;

public interface SmsOtpSender {

    boolean isConfigured();

    default Optional<String> fixedDevelopmentCode() {
        return Optional.empty();
    }

    void sendOtp(String phone, String code);
}
