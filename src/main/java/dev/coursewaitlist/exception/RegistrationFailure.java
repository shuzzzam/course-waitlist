package dev.coursewaitlist.exception;

public final class RegistrationFailure extends RuntimeException {
    public enum Reason { INVALID_ID, UNKNOWN_LEARNER, PREREQUISITE, NO_SEAT }

    private final Reason reason;

    public RegistrationFailure(Reason reason, String detail) {
        super(detail);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
