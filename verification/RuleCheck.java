import dev.coursewaitlist.entity.RegistrationStatus;
import dev.coursewaitlist.exception.RegistrationFailure;
import dev.coursewaitlist.service.EnrollmentRules;
import java.util.ArrayList;

/** JDK-only oracle for the production admission and promotion decisions. */
public final class RuleCheck {
    public static void main(String[] args) {
        int admissions = 0;
        for (int capacity = 1; capacity <= 32; capacity++) {
            for (int occupied = 0; occupied <= capacity; occupied++) {
                var expected = occupied == capacity ? RegistrationStatus.WAITLISTED : RegistrationStatus.ENROLLED;
                require(EnrollmentRules.admit(true, occupied, capacity) == expected, "admission");
                try {
                    EnrollmentRules.admit(false, occupied, capacity);
                    throw new AssertionError("Ineligible learner admitted");
                } catch (RegistrationFailure failure) {
                    require(failure.reason() == RegistrationFailure.Reason.PREREQUISITE, "rejection reason");
                }
                admissions += 2;
            }
        }

        int queues = 0;
        for (int length = 0; length <= 12; length++) {
            for (int mask = 0; mask < (1 << length); mask++) {
                var queue = new ArrayList<Boolean>(length);
                for (int index = 0; index < length; index++) {
                    queue.add((mask & (1 << index)) != 0);
                }
                var plan = EnrollmentRules.planPromotion(queue, Boolean::booleanValue);
                // The least significant set bit denotes the earliest eligible position.
                int expectedPrefix = mask == 0 ? length : Integer.numberOfTrailingZeros(mask);
                require(plan.ineligiblePrefix() == expectedPrefix, "incorrect FIFO prefix, mask=" + mask);
                require(plan.hasSuccessor() == (mask != 0), "incorrect promotion flag, mask=" + mask);
                queues++;
            }
        }
        System.out.printf("PASS: %d admission cases; %d ordered queue cases.%n", admissions, queues);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
