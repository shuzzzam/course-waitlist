package dev.coursewaitlist.service.impl;

import dev.coursewaitlist.dto.*;
import dev.coursewaitlist.entity.*;
import dev.coursewaitlist.exception.RegistrationFailure;
import dev.coursewaitlist.mapper.RegistrationMapper;
import dev.coursewaitlist.repository.*;
import dev.coursewaitlist.service.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static dev.coursewaitlist.entity.RegistrationStatus.*;
import static dev.coursewaitlist.exception.RegistrationFailure.Reason.*;

@Service
@Transactional
public class DefaultRegistrationService implements RegistrationService {
    private static final Logger LOG = LoggerFactory.getLogger(DefaultRegistrationService.class);
    private final OfferingRepository offerings;
    private final LearnerRepository learners;
    private final RegistrationRepository registrations;

    public DefaultRegistrationService(OfferingRepository offerings, LearnerRepository learners,
                                      RegistrationRepository registrations) {
        this.offerings = offerings;
        this.learners = learners;
        this.registrations = registrations;
    }

    @Override
    public EnrollmentResponse enroll(long learnerId) {
        var offering = lockOffering(learnerId);
        var learner = learner(learnerId);
        var existing = registrations.findByOfferingAndLearner(offering, learner);
        if (existing.isPresent()) {
            return RegistrationMapper.enrollment(existing.get(), false);
        }
        long occupied = registrations.countByOfferingAndStatus(offering, ENROLLED);
        var status = EnrollmentRules.admit(learner.meetsPrerequisite(), occupied, offering.capacity());
        var row = registrations.save(new Registration(offering, learner, status));
        LOG.atInfo().addKeyValue("learnerId", learnerId).addKeyValue("status", status)
                .log("Registration assigned");
        return RegistrationMapper.enrollment(row, true);
    }

    @Override
    public DropResponse drop(long learnerId) {
        var offering = lockOffering(learnerId);
        var learner = learner(learnerId);
        var seat = registrations.findByOfferingAndLearner(offering, learner)
                .filter(row -> row.status() == ENROLLED)
                .orElseThrow(() -> new RegistrationFailure(NO_SEAT, "The learner has no enrolled seat to drop."));
        registrations.delete(seat);
        Long promoted = promoteNext(offering);
        LOG.atInfo().addKeyValue("learnerId", learnerId).addKeyValue("promotedLearnerId", promoted)
                .log("Drop processed");
        return RegistrationMapper.dropped(learnerId, promoted);
    }

    private Long promoteNext(Offering offering) {
        var queue = registrations.orderedQueue(offering, WAITLISTED);
        var plan = EnrollmentRules.planPromotion(queue, row -> row.learner().meetsPrerequisite());
        queue.subList(0, plan.ineligiblePrefix()).forEach(registrations::delete);
        if (!plan.hasSuccessor()) {
            return null;
        }
        var successor = queue.get(plan.ineligiblePrefix());
        successor.promote();
        return successor.learner().id();
    }

    private Offering lockOffering(long learnerId) {
        if (learnerId <= 0) {
            throw new RegistrationFailure(INVALID_ID, "learnerId must be positive.");
        }
        return offerings.lockOffering().orElseThrow(() -> new IllegalStateException("Offering seed missing."));
    }

    private Learner learner(long id) {
        return learners.findById(id)
                .orElseThrow(() -> new RegistrationFailure(UNKNOWN_LEARNER, "Unknown learner."));
    }
}
