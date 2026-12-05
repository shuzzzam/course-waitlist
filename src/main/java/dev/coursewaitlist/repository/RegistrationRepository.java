package dev.coursewaitlist.repository;

import dev.coursewaitlist.entity.*;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

public interface RegistrationRepository extends JpaRepository<Registration, Long> {
    Optional<Registration> findByOfferingAndLearner(Offering offering, Learner learner);
    long countByOfferingAndStatus(Offering offering, RegistrationStatus status);

    @Query("""
        select r from Registration r join fetch r.learner
        where r.offering = :offering and r.status = :status order by r.id
        """)
    List<Registration> orderedQueue(Offering offering, RegistrationStatus status);
}
