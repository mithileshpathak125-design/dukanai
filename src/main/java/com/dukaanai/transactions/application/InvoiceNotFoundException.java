package com.dukaanai.transactions.application;

public class InvoiceNotFoundException extends RuntimeException {

    public InvoiceNotFoundException() {
        super("Invoice was not found.");
    }

    public InvoiceNotFoundException(String message) {
        super(message);
    }
}
