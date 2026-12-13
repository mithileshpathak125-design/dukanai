package com.dukaanai.business.application;

public class PhoneAlreadyRegisteredException extends RuntimeException {

    public PhoneAlreadyRegisteredException() {
        super("This phone number is already registered.");
    }
}
