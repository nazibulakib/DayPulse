package com.daypulse.util;

/**
 * Thrown when an optional external API provider (such as Jamendo) has not been configured
 * with a user-supplied client ID.
 */
public class MissingClientIdException extends Exception {

    private final String providerName;

    public MissingClientIdException(String providerName, String message) {
        super(message);
        this.providerName = providerName;
    }

    public String getProviderName() {
        return providerName;
    }
}
