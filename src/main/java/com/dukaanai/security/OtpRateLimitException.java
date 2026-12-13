package com.dukaanai.security;

public class OtpRateLimitException extends RuntimeException {

    public OtpRateLimitException() {
        super("A verification code was requested recently. Please wait before requesting another.");
    }
}
