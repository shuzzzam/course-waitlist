package dev.coursewaitlist.repository;

import dev.coursewaitlist.entity.Offering;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

public interface OfferingRepository extends JpaRepository<Offering, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Offering o where o.id = 1")
    Optional<Offering> lockOffering();
}
