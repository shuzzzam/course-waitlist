package dev.coursewaitlist.mapper;

import dev.coursewaitlist.dto.*;
import dev.coursewaitlist.entity.Registration;

public final class RegistrationMapper {
    private RegistrationMapper() {}

    public static EnrollmentResponse enrollment(Registration row, boolean created) {
        return new EnrollmentResponse(row.learner().id(), row.status(), created);
    }

    public static DropResponse dropped(long learnerId, Long promotedId) {
        return new DropResponse(learnerId, promotedId);
    }
}
