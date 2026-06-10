package com.firstclub.membership.service;

import com.firstclub.membership.data.Store;
import com.firstclub.membership.model.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

public class MembershipService {
    private final Store store;
    private final Map<Long, Lock> userLocks = new ConcurrentHashMap<>();
    private final Map<Long, Lock> membershipLocks = new ConcurrentHashMap<>();

    public MembershipService(Store store) {
        this.store = store;
    }

    private Lock getUserLock(Long userId) {
        return userLocks.computeIfAbsent(userId, k -> new ReentrantLock());
    }

    private Lock getMembershipLock(Long membershipId) {
        return membershipLocks.computeIfAbsent(membershipId, k -> new ReentrantLock());
    }

    public List<Plan> allPlans() {
        return store.plans.values().stream()
            .filter(Plan::active)
            .sorted(Comparator.comparing(Plan::id))
            .collect(Collectors.toList());
    }

    public Plan planById(Long id) {
        return store.plans.get(id);
    }

    public List<Tier> allTiers() {
        return store.tiers.values().stream()
            .sorted(Comparator.comparingInt(Tier::rank))
            .collect(Collectors.toList());
    }

    public Tier tierById(Long id) {
        return store.tiers.get(id);
    }

    public User userById(Long id) {
        return store.users.get(id);
    }

    public Stats statsByUser(Long userId) {
        return store.stats.get(userId);
    }

    public User createUser(String name, String email, String cohort) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Name is required");
        }
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email is required");
        }

        synchronized (this) {
            boolean emailTaken = store.users.values().stream()
                .anyMatch(u -> u.email().equals(email));
            if (emailTaken) {
                throw new IllegalStateException("Email already registered");
            }

            Long id = store.nextUser();
            User user = new User(id, name, email, LocalDateTime.now(), cohort);
            store.users.put(id, user);
            store.stats.put(id, new Stats(id, 0, 0, 0, 0));
            return user;
        }
    }

    public Membership subscribe(Long userId, Long planId, Long tierId, boolean autoRenew) {
        if (userId == null || planId == null || tierId == null) {
            throw new IllegalArgumentException("userId, planId, and tierId are required");
        }

        Plan plan = planById(planId);
        if (plan == null) {
            throw new IllegalArgumentException("Plan not found");
        }

        Tier tier = tierById(tierId);
        if (tier == null) {
            throw new IllegalArgumentException("Tier not found");
        }

        User user = userById(userId);
        if (user == null) {
            throw new IllegalArgumentException("User not found");
        }

        validateTierEligibility(user, tier);

        Lock lock = getUserLock(userId);
        lock.lock();
        try {
            boolean hasActive = store.memberships.values().stream()
                .filter(m -> m.userId().equals(userId))
                .anyMatch(Membership::isActive);
            if (hasActive) {
                throw new IllegalStateException("User already has an active membership");
            }

            LocalDateTime now = LocalDateTime.now();
            LocalDateTime endsAt = switch (plan.cycle()) {
                case MONTHLY -> now.plusMonths(1);
                case QUARTERLY -> now.plusMonths(3);
                case YEARLY -> now.plusYears(1);
            };

            Membership membership = new Membership(
                store.nextMembership(),
                userId, planId, tierId,
                now, endsAt, autoRenew
            );

            store.memberships.put(membership.id(), membership);
            return membership;
        } finally {
            lock.unlock();
        }
    }

    public Membership currentMembership(Long userId) {
        return store.memberships.values().stream()
            .filter(m -> m.userId().equals(userId))
            .filter(m -> m.status() != MembershipStatus.CANCELLED)
            .max(Comparator.comparing(Membership::startedAt))
            .orElse(null);
    }

    public Membership upgrade(Long membershipId, Long newTierId) {
        Membership membership = store.memberships.get(membershipId);
        if (membership == null) {
            throw new IllegalArgumentException("Membership not found");
        }

        Lock lock = getMembershipLock(membershipId);
        lock.lock();
        try {
            if (!membership.isActive()) {
                throw new IllegalStateException("Membership is not active");
            }

            Tier currentTier = store.tiers.get(membership.tierId());
            Tier newTier = store.tiers.get(newTierId);
            if (newTier == null) {
                throw new IllegalArgumentException("Tier not found");
            }
            if (newTier.rank() <= currentTier.rank()) {
                throw new IllegalStateException("Can only upgrade to a higher tier");
            }

            User user = userById(membership.userId());
            validateTierEligibility(user, newTier);

            membership.tierId(newTierId);
            return membership;
        } finally {
            lock.unlock();
        }
    }

    public Membership downgrade(Long membershipId, Long newTierId) {
        Membership membership = store.memberships.get(membershipId);
        if (membership == null) {
            throw new IllegalArgumentException("Membership not found");
        }

        Lock lock = getMembershipLock(membershipId);
        lock.lock();
        try {
            if (!membership.isActive()) {
                throw new IllegalStateException("Membership is not active");
            }

            Tier currentTier = store.tiers.get(membership.tierId());
            Tier newTier = store.tiers.get(newTierId);
            if (newTier == null) {
                throw new IllegalArgumentException("Tier not found");
            }
            if (newTier.rank() >= currentTier.rank()) {
                throw new IllegalStateException("Can only downgrade to a lower tier");
            }

            User user = userById(membership.userId());
            validateTierEligibility(user, newTier);

            membership.tierId(newTierId);
            return membership;
        } finally {
            lock.unlock();
        }
    }

    public Membership cancel(Long membershipId) {
        Membership membership = store.memberships.get(membershipId);
        if (membership == null) {
            throw new IllegalArgumentException("Membership not found");
        }

        Lock lock = getMembershipLock(membershipId);
        lock.lock();
        try {
            if (membership.status() != MembershipStatus.ACTIVE) {
                throw new IllegalStateException("Can only cancel active memberships");
            }

            membership.status(MembershipStatus.CANCELLED);
            membership.cancelledAt(LocalDateTime.now());
            return membership;
        } finally {
            lock.unlock();
        }
    }

    public Membership renew(Long membershipId) {
        Membership membership = store.memberships.get(membershipId);
        if (membership == null) {
            throw new IllegalArgumentException("Membership not found");
        }

        Lock lock = getMembershipLock(membershipId);
        lock.lock();
        try {
            if (membership.status() != MembershipStatus.ACTIVE) {
                throw new IllegalStateException("Only active memberships can be renewed");
            }

            Plan plan = planById(membership.planId());
            if (plan == null) {
                throw new IllegalStateException("Associated plan not found");
            }

            LocalDateTime base = membership.endsAt().isAfter(LocalDateTime.now())
                ? membership.endsAt()
                : LocalDateTime.now();

            LocalDateTime extension = switch (plan.cycle()) {
                case MONTHLY -> base.plusMonths(1);
                case QUARTERLY -> base.plusMonths(3);
                case YEARLY -> base.plusYears(1);
            };

            membership.endsAt(extension);
            return membership;
        } finally {
            lock.unlock();
        }
    }

    public List<Benefit> benefitsForUser(Long userId) {
        Membership membership = currentMembership(userId);
        if (membership == null || !membership.isActive()) {
            return List.of();
        }

        Tier tier = store.tiers.get(membership.tierId());
        if (tier == null) return List.of();

        return tier.benefits();
    }

    public Tier evaluateTier(Long userId) {
        User user = store.users.get(userId);
        if (user == null) return store.tiers.get(1L);

        Stats stat = store.stats.get(userId);
        if (stat == null) return store.tiers.get(1L);

        return store.tiers.values().stream()
            .sorted((a, b) -> Integer.compare(b.rank(), a.rank()))
            .filter(t -> stat.totalOrders() >= t.criteria().minOrders())
            .filter(t -> {
                BigDecimal minSpend = BigDecimal.valueOf(t.criteria().minMonthlySpend());
                return BigDecimal.valueOf(stat.thisMonthSpent()).compareTo(minSpend) >= 0;
            })
            .filter(t -> t.criteria().cohort() == null || t.criteria().cohort().equals(user.cohort()))
            .findFirst()
            .orElse(store.tiers.get(1L));
    }

    public void recordOrder(Long userId, double amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Order amount must be positive");
        }

        Stats stat = store.stats.computeIfAbsent(userId, k -> new Stats(k, 0, 0, 0, 0));
        stat.addOrder(amount);

        Membership membership = currentMembership(userId);
        if (membership == null || !membership.isActive()) return;

        Lock lock = getMembershipLock(membership.id());
        lock.lock();
        try {
            if (!membership.isActive()) return;

            Tier evaluated = evaluateTier(userId);
            Tier current = store.tiers.get(membership.tierId());

            if (evaluated.rank() != current.rank()) {
                membership.tierId(evaluated.id());
            }
        } finally {
            lock.unlock();
        }
    }

    public int expireMemberships() {
        LocalDateTime now = LocalDateTime.now();
        int count = 0;
        for (Membership m : store.memberships.values()) {
            if (m.status() != MembershipStatus.ACTIVE) continue;
            if (!m.endsAt().isBefore(now)) continue;

            Lock lock = getMembershipLock(m.id());
            lock.lock();
            try {
                if (m.status() == MembershipStatus.ACTIVE && m.endsAt().isBefore(now)) {
                    m.status(MembershipStatus.EXPIRED);
                    count++;
                }
            } finally {
                lock.unlock();
            }
        }
        return count;
    }

    public int processAutoRenewals() {
        LocalDateTime now = LocalDateTime.now();
        int count = 0;
        for (Membership m : store.memberships.values()) {
            if (m.status() != MembershipStatus.ACTIVE) continue;
            if (!m.autoRenew()) continue;
            if (!m.endsAt().isBefore(now.plusDays(1))) continue;

            Lock lock = getMembershipLock(m.id());
            lock.lock();
            try {
                if (m.status() == MembershipStatus.ACTIVE && m.autoRenew() &&
                    m.endsAt().isBefore(now.plusDays(1))) {
                    try {
                        renew(m.id());
                        count++;
                    } catch (IllegalStateException ignored) {
                    }
                }
            } finally {
                lock.unlock();
            }
        }
        return count;
    }

    private void validateTierEligibility(User user, Tier tier) {
        Stats stat = store.stats.get(user.id());

        if (stat == null && tier.criteria().minOrders() > 0) {
            throw new IllegalStateException("User does not meet tier criteria: not enough orders");
        }
        if (stat != null && stat.totalOrders() < tier.criteria().minOrders()) {
            throw new IllegalStateException("User does not meet tier criteria: need " +
                tier.criteria().minOrders() + " orders, has " + stat.totalOrders());
        }
        if (stat != null) {
            BigDecimal userSpend = BigDecimal.valueOf(stat.thisMonthSpent());
            BigDecimal minSpend = BigDecimal.valueOf(tier.criteria().minMonthlySpend());
            if (userSpend.compareTo(minSpend) < 0) {
                throw new IllegalStateException("User does not meet tier criteria: need $" +
                    tier.criteria().minMonthlySpend() + " monthly spend");
            }
        }
        if (tier.criteria().cohort() != null && !tier.criteria().cohort().equals(user.cohort())) {
            throw new IllegalStateException("User does not meet tier criteria: requires " +
                tier.criteria().cohort() + " cohort");
        }
    }
}
