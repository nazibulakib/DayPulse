package com.daypulse.exception;

/**
 * Thrown when a network operation cannot complete because the device is offline,
 * simulate-offline is active, or a remote host is unreachable.
 */
public class NetworkUnavailableException extends Exception {

    public NetworkUnavailableException(String message) {
        super(message);
    }

    public NetworkUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
