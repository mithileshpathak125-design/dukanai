package com.dukaanai.business.application;

public class BusinessEmailAlreadyRegisteredException extends RuntimeException {

    public BusinessEmailAlreadyRegisteredException() {
        super("An account already exists for this email address.");
    }
}
