package com.resqnow.auth.exception;

public class InvalidSocialTokenException extends RuntimeException {

    public InvalidSocialTokenException(String message) {
        super(message);
    }
}
