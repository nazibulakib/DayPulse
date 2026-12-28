package com.daypulse.exception;

/**
 * Thrown when a remote API response, HTML document, or feed payload cannot be parsed
 * or violates structural/size expectations.
 */
public class ParseFailedException extends Exception {

    public ParseFailedException(String message) {
        super(message);
    }

    public ParseFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
