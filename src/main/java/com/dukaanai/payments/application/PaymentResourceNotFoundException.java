package com.dukaanai.payments.application;

public class PaymentResourceNotFoundException extends RuntimeException {

    public PaymentResourceNotFoundException(String message) {
        super(message);
    }
}
