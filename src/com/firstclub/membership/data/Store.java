package com.firstclub.membership.data;

import com.firstclub.membership.model.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class Store {
    public final Map<Long, User> users = new ConcurrentHashMap<>();
    public final Map<Long, Plan> plans = new ConcurrentHashMap<>();
    public final Map<Long, Tier> tiers = new ConcurrentHashMap<>();
    public final Map<Long, Membership> memberships = new ConcurrentHashMap<>();
    public final Map<Long, Stats> stats = new ConcurrentHashMap<>();

    public final AtomicLong userSeq = new AtomicLong(1);
    public final AtomicLong planSeq = new AtomicLong(1);
    public final AtomicLong tierSeq = new AtomicLong(1);
    public final AtomicLong membershipSeq = new AtomicLong(1);
    public final AtomicLong statsSeq = new AtomicLong(1);

    public void seedAll() {
        seedPlans();
        seedTiers();
        seedUsers();
    }

    private void seedPlans() {
        plans.put(nextPlan(), new Plan(1L, "Starter", BillingCycle.MONTHLY, new BigDecimal("9.99")));
        plans.put(nextPlan(), new Plan(2L, "Growth", BillingCycle.QUARTERLY, new BigDecimal("24.99")));
        plans.put(nextPlan(), new Plan(3L, "Pro", BillingCycle.YEARLY, new BigDecimal("79.99")));
    }

    private void seedTiers() {
        var silver = new Tier(1L, "Silver", 1,
            new Tier.Criteria(0, 0),
            List.of(
                new Benefit(BenefitType.FREE_DELIVERY, "threshold=50"),
                new Benefit(BenefitType.EXTRA_DISCOUNT, "percent=5")
            ));

        var gold = new Tier(2L, "Gold", 2,
            new Tier.Criteria(5, 500),
            List.of(
                new Benefit(BenefitType.FREE_DELIVERY, "threshold=0"),
                new Benefit(BenefitType.EXTRA_DISCOUNT, "percent=10"),
                new Benefit(BenefitType.EXCLUSIVE_DEALS, "early_access=true")
            ));

        var platinum = new Tier(3L, "Platinum", 3,
            new Tier.Criteria(15, 1500),
            List.of(
                new Benefit(BenefitType.FREE_DELIVERY, "threshold=0"),
                new Benefit(BenefitType.EXTRA_DISCOUNT, "percent=20"),
                new Benefit(BenefitType.EXCLUSIVE_DEALS, "early_access=true"),
                new Benefit(BenefitType.PRIORITY_SUPPORT, "response_minutes=30")
            ));

        var vip = new Tier(4L, "VIP", 4,
            new Tier.Criteria(0, 0, "VIP"),
            List.of(
                new Benefit(BenefitType.FREE_DELIVERY, "threshold=0"),
                new Benefit(BenefitType.EXTRA_DISCOUNT, "percent=25"),
                new Benefit(BenefitType.EXCLUSIVE_DEALS, "early_access=true"),
                new Benefit(BenefitType.PRIORITY_SUPPORT, "response_minutes=15")
            ));

        tiers.put(1L, silver);
        tiers.put(2L, gold);
        tiers.put(3L, platinum);
        tiers.put(4L, vip);
        tierSeq.set(5);
    }

    private void seedUsers() {
        var a = nextUser();
        var b = nextUser();
        var c = nextUser();

        var alice = new User(a, "Alice", "alice@example.com", LocalDateTime.now().minusMonths(2), "WELCOME2024");
        var bob = new User(b, "Bob", "bob@example.com", LocalDateTime.now().minusMonths(1), "WELCOME2024");
        var carol = new User(c, "Carol", "carol@example.com", LocalDateTime.now().minusWeeks(2), "VIP");

        users.put(a, alice);
        users.put(b, bob);
        users.put(c, carol);

        stats.put(a, new Stats(a, 8, 1200, 3, 450));
        stats.put(b, new Stats(b, 2, 180, 2, 180));
        stats.put(c, new Stats(c, 20, 3500, 8, 1200));
    }

    public Long nextUser() { return userSeq.getAndIncrement(); }
    public Long nextPlan() { return planSeq.getAndIncrement(); }
    public Long nextTier() { return tierSeq.getAndIncrement(); }
    public Long nextMembership() { return membershipSeq.getAndIncrement(); }
    public Long nextStats() { return statsSeq.getAndIncrement(); }
}
