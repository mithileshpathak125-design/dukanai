package com.dukaanai.security;

public class InvalidOtpException extends RuntimeException {

    public InvalidOtpException() {
        super("The phone number or verification code is incorrect or expired.");
    }
}
