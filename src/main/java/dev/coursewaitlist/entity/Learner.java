package dev.coursewaitlist.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class Learner {
    @Id
    private Long id;
    private boolean prerequisiteMet;

    protected Learner() {}

    public long id() {
        return id;
    }

    public boolean meetsPrerequisite() {
        return prerequisiteMet;
    }
}
