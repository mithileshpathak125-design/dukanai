package com.dukaanai.business.application;

public class InvalidBusinessRegistrationException extends RuntimeException {

    public InvalidBusinessRegistrationException(String message) {
        super(message);
    }
}
