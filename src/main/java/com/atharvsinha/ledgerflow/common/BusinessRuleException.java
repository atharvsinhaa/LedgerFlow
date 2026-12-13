package com.atharvsinha.ledgerflow.common;

import org.springframework.http.HttpStatus;

/** The request was well-formed but breaks a business rule (HTTP 422). */
public class BusinessRuleException extends ApiException {
    public BusinessRuleException(String code, String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
