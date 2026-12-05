package dev.coursewaitlist.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class Registration {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Offering offering;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Learner learner;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private RegistrationStatus status;

    protected Registration() {}

    public Registration(Offering offering, Learner learner, RegistrationStatus status) {
        this.offering = offering;
        this.learner = learner;
        this.status = status;
    }

    public Learner learner() {
        return learner;
    }

    public RegistrationStatus status() {
        return status;
    }

    public void promote() {
        if (status != RegistrationStatus.WAITLISTED) {
            throw new IllegalStateException("Only a waiting registration can be promoted.");
        }
        status = RegistrationStatus.ENROLLED;
    }
}
