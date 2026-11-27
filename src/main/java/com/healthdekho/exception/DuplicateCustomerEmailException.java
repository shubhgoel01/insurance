package com.healthdekho.exception;

public class DuplicateCustomerEmailException extends RuntimeException {

    public DuplicateCustomerEmailException() {
        super("A customer with this email is already registered.");
    }
}
