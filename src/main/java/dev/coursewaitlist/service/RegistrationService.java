package dev.coursewaitlist.service;

import dev.coursewaitlist.dto.*;

public interface RegistrationService {
    EnrollmentResponse enroll(long learnerId);
    DropResponse drop(long learnerId);
}
