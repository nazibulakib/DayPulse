package com.daypulse.util;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Functional outcome wrapper representing either a successful value or a user-friendly failure.
 *
 * @param <T> value type on success
 */
public final class Result<T> {

    private final T value;
    private final String errorMessage;
    private final Throwable cause;

    private Result(T value, String errorMessage, Throwable cause) {
        this.value = value;
        this.errorMessage = errorMessage;
        this.cause = cause;
    }

    public static <T> Result<T> ok(T value) {
        return new Result<>(Objects.requireNonNull(value, "Result value must not be null"), null, null);
    }

    public static <T> Result<T> failure(String errorMessage) {
        return new Result<>(null, errorMessage != null ? errorMessage : "Operation failed", null);
    }

    public static <T> Result<T> failure(String errorMessage, Throwable cause) {
        String msg = (errorMessage != null && !errorMessage.isBlank())
                ? errorMessage
                : (cause != null ? cause.getMessage() : "Operation failed");
        return new Result<>(null, msg, cause);
    }

    public boolean isOk() {
        return value != null;
    }

    public boolean isFailure() {
        return value == null;
    }

    public T value() {
        if (value == null) {
            throw new IllegalStateException("Result is a failure: " + errorMessage);
        }
        return value;
    }

    public Optional<T> toOptional() {
        return Optional.ofNullable(value);
    }

    public String errorMessage() {
        return errorMessage;
    }

    public Throwable cause() {
        return cause;
    }

    public <U> Result<U> map(Function<T, U> mapper) {
        if (isFailure()) {
            return Result.failure(errorMessage, cause);
        }
        return Result.ok(mapper.apply(value));
    }
}
