package com.dukaanai.accounting.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidAccountingQueryException extends RuntimeException {

    public InvalidAccountingQueryException(String message) {
        super(message);
    }
}
