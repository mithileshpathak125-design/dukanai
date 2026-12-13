package com.dukaanai.common;

public class InvalidPhoneNumberException extends RuntimeException {

    public InvalidPhoneNumberException() {
        super("Enter a valid phone number in international format or a 10-digit Indian number.");
    }
}
