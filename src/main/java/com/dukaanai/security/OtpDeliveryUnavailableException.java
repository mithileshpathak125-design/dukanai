package com.dukaanai.security;

public class OtpDeliveryUnavailableException extends RuntimeException {

    public OtpDeliveryUnavailableException() {
        super("Phone verification is not configured. Configure an SMS delivery provider and try again.");
    }
}
