package com.dukaanai.inventory.application;

public class InvalidInventoryRequestException extends RuntimeException {

    public InvalidInventoryRequestException(String message) {
        super(message);
    }
}
