package dev.coursewaitlist.service;

import dev.coursewaitlist.entity.RegistrationStatus;
import dev.coursewaitlist.exception.RegistrationFailure;
import java.util.List;
import java.util.function.Predicate;
import static dev.coursewaitlist.exception.RegistrationFailure.Reason.PREREQUISITE;

public final class EnrollmentRules {
    public record PromotionPlan(int ineligiblePrefix, boolean hasSuccessor) {}

    private EnrollmentRules() {}

    public static RegistrationStatus admit(boolean eligible, long occupied, int capacity) {
        if (!eligible) {
            throw new RegistrationFailure(PREREQUISITE, "The learner has not completed the prerequisite.");
        }
        return occupied < capacity ? RegistrationStatus.ENROLLED : RegistrationStatus.WAITLISTED;
    }

    public static <T> PromotionPlan planPromotion(List<T> queue, Predicate<T> eligible) {
        int skipped = 0;
        for (var candidate : queue) {
            if (eligible.test(candidate)) {
                return new PromotionPlan(skipped, true);
            }
            skipped++;
        }
        return new PromotionPlan(skipped, false);
    }
}
