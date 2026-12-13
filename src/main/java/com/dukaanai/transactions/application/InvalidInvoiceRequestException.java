package com.dukaanai.transactions.application;

public class InvalidInvoiceRequestException extends RuntimeException {

    public InvalidInvoiceRequestException(String message) {
        super(message);
    }
}
