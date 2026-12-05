package dev.coursewaitlist;

import dev.coursewaitlist.entity.*;
import dev.coursewaitlist.exception.RegistrationFailure;
import dev.coursewaitlist.repository.*;
import dev.coursewaitlist.service.impl.DefaultRegistrationService;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import static dev.coursewaitlist.entity.RegistrationStatus.*;
import static dev.coursewaitlist.exception.RegistrationFailure.Reason.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DefaultRegistrationServiceTest {
    @Mock OfferingRepository offerings;
    @Mock LearnerRepository learners;
    @Mock RegistrationRepository rows;
    @Mock Offering offering;
    @Mock Learner learner;
    @InjectMocks DefaultRegistrationService service;

    void knownLearner() {
        when(offerings.lockOffering()).thenReturn(Optional.of(offering));
        when(learners.findById(1L)).thenReturn(Optional.of(learner));
    }

    @ParameterizedTest
    @CsvSource({"0, ENROLLED", "1, ENROLLED", "2, WAITLISTED"})
    void assignsSeatOrQueue(long occupied, RegistrationStatus expected) {
        knownLearner();
        when(learner.id()).thenReturn(1L);
        when(learner.meetsPrerequisite()).thenReturn(true);
        when(offering.capacity()).thenReturn(2);
        when(rows.countByOfferingAndStatus(offering, ENROLLED)).thenReturn(occupied);
        when(rows.save(any(Registration.class))).thenAnswer(call -> call.getArgument(0));
        var response = service.enroll(1);
        assertEquals(expected, response.status());
        assertEquals(1L, response.learnerId());
        assertTrue(response.created());
    }

    @ParameterizedTest
    @EnumSource(RegistrationStatus.class)
    void retryReturnsCurrentState(RegistrationStatus status) {
        knownLearner();
        var existing = new Registration(offering, learner, status);
        when(rows.findByOfferingAndLearner(offering, learner)).thenReturn(Optional.of(existing));
        var response = service.enroll(1);
        assertFalse(response.created());
        assertEquals(status, response.status());
        verify(rows, never()).save(any());
    }

    @Test
    void prerequisiteFailureWritesNothing() {
        knownLearner();
        assertEquals(PREREQUISITE, assertThrows(RegistrationFailure.class, () -> service.enroll(1)).reason());
        verify(rows, never()).save(any());
    }

    @Test
    void dropRemovesRevokedHeadAndPromotesEarliestEligible() {
        knownLearner();
        var seat = new Registration(offering, learner, ENROLLED);
        var revoked = new Registration(offering, mock(Learner.class), WAITLISTED);
        var eligible = mock(Learner.class);
        when(eligible.id()).thenReturn(3L);
        when(eligible.meetsPrerequisite()).thenReturn(true);
        var first = new Registration(offering, eligible, WAITLISTED);
        var later = new Registration(offering, mock(Learner.class), WAITLISTED);
        when(rows.findByOfferingAndLearner(offering, learner)).thenReturn(Optional.of(seat));
        when(rows.orderedQueue(offering, WAITLISTED)).thenReturn(List.of(revoked, first, later));
        assertEquals(Long.valueOf(3), service.drop(1).promotedLearnerId());
        verify(rows).delete(seat);
        verify(rows).delete(revoked);
        assertEquals(ENROLLED, first.status());
        assertEquals(WAITLISTED, later.status());
    }

    @Test
    void dropWithoutActiveSeatLeavesQueueUntouched() {
        knownLearner();
        assertEquals(NO_SEAT, assertThrows(RegistrationFailure.class, () -> service.drop(1)).reason());
        verify(rows, never()).delete(any());
        verify(rows, never()).orderedQueue(any(), any());
    }

    @Test
    void invalidIdDoesNotAcquireLock() {
        assertEquals(INVALID_ID, assertThrows(RegistrationFailure.class, () -> service.drop(0)).reason());
        verifyNoInteractions(offerings, learners, rows);
    }
}
