package com.daypulse.exception;

/**
 * Thrown when reading or writing local data in the {@code ~/.daypulse} vault fails.
 */
public class VaultException extends Exception {

    public VaultException(String message) {
        super(message);
    }

    public VaultException(String message, Throwable cause) {
        super(message, cause);
    }
}
