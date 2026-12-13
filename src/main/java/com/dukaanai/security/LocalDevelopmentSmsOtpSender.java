package com.dukaanai.security;

import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local")
public class LocalDevelopmentSmsOtpSender implements SmsOtpSender {

    private final String otpCode;

    public LocalDevelopmentSmsOtpSender(
            @Value("${dukaanai.auth.otp.fixed-code}") String otpCode) {
        this.otpCode = otpCode;
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public Optional<String> fixedDevelopmentCode() {
        return Optional.of(otpCode);
    }

    @Override
    public void sendOtp(String phone, String code) {
        // The local profile uses a documented fixed code and never sends SMS.
    }
}
