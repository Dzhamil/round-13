package com.round13.backend.module.auth.phone;

public class PhoneVerificationException extends RuntimeException {
    public enum Reason { INVALID_CODE, EXPIRED, RATE_LIMITED, ATTEMPTS_EXHAUSTED, CONFLICT, UNAVAILABLE }

    private final Reason reason;

    public PhoneVerificationException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
