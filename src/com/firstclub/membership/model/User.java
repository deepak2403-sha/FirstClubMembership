package com.firstclub.membership.model;

import java.time.LocalDateTime;

public class User {
    private Long id;
    private String name;
    private String email;
    private LocalDateTime joinedAt;
    private String cohort;

    public User() {}

    public User(Long id, String name, String email, LocalDateTime joinedAt, String cohort) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.joinedAt = joinedAt;
        this.cohort = cohort;
    }

    public Long id() { return id; }
    public void id(Long id) { this.id = id; }
    public String name() { return name; }
    public void name(String name) { this.name = name; }
    public String email() { return email; }
    public void email(String email) { this.email = email; }
    public LocalDateTime joinedAt() { return joinedAt; }
    public void joinedAt(LocalDateTime v) { this.joinedAt = v; }
    public String cohort() { return cohort; }
    public void cohort(String v) { this.cohort = v; }
}
