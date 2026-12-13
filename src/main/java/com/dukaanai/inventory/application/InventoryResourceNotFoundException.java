package com.dukaanai.inventory.application;

public class InventoryResourceNotFoundException extends RuntimeException {

    public InventoryResourceNotFoundException(String message) {
        super(message);
    }
}
