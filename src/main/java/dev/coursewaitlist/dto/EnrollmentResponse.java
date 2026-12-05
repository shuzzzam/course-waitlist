package dev.coursewaitlist.dto;

import dev.coursewaitlist.entity.RegistrationStatus;

public record EnrollmentResponse(long learnerId, RegistrationStatus status, boolean created) {}
