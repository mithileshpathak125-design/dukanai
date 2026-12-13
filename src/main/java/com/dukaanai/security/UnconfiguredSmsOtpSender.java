package com.dukaanai.security;

public class UnconfiguredSmsOtpSender implements SmsOtpSender {

    @Override
    public boolean isConfigured() {
        return false;
    }

    @Override
    public void sendOtp(String phone, String code) {
        throw new OtpDeliveryUnavailableException();
    }
}
