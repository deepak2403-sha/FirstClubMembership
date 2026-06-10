package com.firstclub.membership.model;

import java.time.LocalDateTime;
import java.util.List;

public class Membership {
    private Long id;
    private Long userId;
    private Long planId;
    private Long tierId;
    private MembershipStatus status;
    private LocalDateTime startedAt;
    private LocalDateTime endsAt;
    private boolean autoRenew;
    private LocalDateTime cancelledAt;

    public Membership() {}

    public Membership(Long id, Long userId, Long planId, Long tierId,
                      LocalDateTime startedAt, LocalDateTime endsAt, boolean autoRenew) {
        this.id = id;
        this.userId = userId;
        this.planId = planId;
        this.tierId = tierId;
        this.status = MembershipStatus.ACTIVE;
        this.startedAt = startedAt;
        this.endsAt = endsAt;
        this.autoRenew = autoRenew;
    }

    public Long id() { return id; }
    public void id(Long id) { this.id = id; }
    public Long userId() { return userId; }
    public void userId(Long v) { this.userId = v; }
    public Long planId() { return planId; }
    public void planId(Long v) { this.planId = v; }
    public Long tierId() { return tierId; }
    public void tierId(Long v) { this.tierId = v; }
    public MembershipStatus status() { return status; }
    public void status(MembershipStatus v) { this.status = v; }
    public LocalDateTime startedAt() { return startedAt; }
    public void startedAt(LocalDateTime v) { this.startedAt = v; }
    public LocalDateTime endsAt() { return endsAt; }
    public void endsAt(LocalDateTime v) { this.endsAt = v; }
    public boolean autoRenew() { return autoRenew; }
    public void autoRenew(boolean v) { this.autoRenew = v; }
    public LocalDateTime cancelledAt() { return cancelledAt; }
    public void cancelledAt(LocalDateTime v) { this.cancelledAt = v; }

    public boolean isActive() {
        return status == MembershipStatus.ACTIVE && endsAt.isAfter(LocalDateTime.now());
    }
}
