package dev.coursewaitlist.repository;

import dev.coursewaitlist.entity.Learner;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LearnerRepository extends JpaRepository<Learner, Long> {}
