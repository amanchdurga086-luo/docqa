package com.aman.docqa.auth;

public class EmailAlreadyExistsException extends RuntimeException {

    public EmailAlreadyExistsException(String email) {
        super("An account already exists for email: " + email);
    }

    public EmailAlreadyExistsException(String email, Throwable cause) {
        super("An account already exists for email: " + email, cause);
    }
}
