package dev.coursewaitlist.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record EnrollmentRequest(@NotNull @Positive Long learnerId) {}
