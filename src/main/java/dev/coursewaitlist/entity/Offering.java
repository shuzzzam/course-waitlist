package dev.coursewaitlist.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class Offering {
    @Id
    private Long id;
    private int capacity;

    protected Offering() {}

    public int capacity() {
        return capacity;
    }
}
