package com.dukaanai.catalog.application;

public class CatalogResourceNotFoundException extends RuntimeException {

    public CatalogResourceNotFoundException(String message) {
        super(message);
    }
}
