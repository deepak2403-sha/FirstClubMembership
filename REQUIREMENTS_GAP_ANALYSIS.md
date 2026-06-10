# Requirements Validation Against PDF

Source: `/Users/deepak.sharma/Downloads/Membership Program (2) (1) (1).pdf`

---

## Requirement 1: Membership Plans

**PDF Says:** Users can choose from Monthly, Quarterly, and Yearly membership plans. Each plan comes with specific pricing.

**Status:** ✅ COVERED

| Plan | Cycle | Price | In Code |
|------|-------|-------|---------|
| Starter | MONTHLY | $9.99 | `Store.seedPlans()` |
| Growth | QUARTERLY | $24.99 | `Store.seedPlans()` |
| Pro | YEARLY | $79.99 | `Store.seedPlans()` |

Subscription durations calculated in `MembershipService.subscribe()`:
```java
switch (plan.cycle()) {
    case MONTHLY -> now.plusMonths(1);
    case QUARTERLY -> now.plusMonths(3);
    case YEARLY -> now.plusYears(1);
}
```

---

## Requirement 2: Membership Benefits (Optional / Configurable)

**PDF Says:**
- Free delivery on eligible orders
- Extra X% discount on selected items or categories
- Access to exclusive deals and early access to sales
- Optional: Priority support for premium members
- Each tier unlocks additional perks — should be configurable

**Status:** ✅ COVERED (but implementation needs refinement)

| Benefit | Type | In Tier | Config |
|---------|------|---------|--------|
| Free delivery (threshold $50) | FREE_DELIVERY | Silver | `"threshold=50"` |
| 5% extra discount | EXTRA_DISCOUNT | Silver | `"percent=5"` |
| Free delivery (always) | FREE_DELIVERY | Gold | `"threshold=0"` |
| 10% extra discount | EXTRA_DISCOUNT | Gold | `"percent=10"` |
| Exclusive deals + early access | EXCLUSIVE_DEALS | Gold | `"early_access=true"` |
| Free delivery (always) | FREE_DELIVERY | Platinum | `"threshold=0"` |
| 20% extra discount | EXTRA_DISCOUNT | Platinum | `"percent=20"` |
| Exclusive deals + early access | EXCLUSIVE_DEALS | Platinum | `"early_access=true"` |
| Priority support (30 min response) | PRIORITY_SUPPORT | Platinum | `"response_minutes=30"` |

**What's missing:** Benefits are currently attached to tiers only. The PDF says "Each plan comes with specific pricing" and benefits could be plan-specific too. Right now all users on Gold get the same benefits regardless of plan. For true configurability per (plan × tier), we'd need a composite key.

---

## Requirement 3: User Actions

**PDF Says:**
- Get Membership Plans and Tier to be selected by the user
- Subscribe to a plan (plan + tier)
- Upgrade, downgrade (Membership Tier), or cancel a subscription
- Track current membership and expiry

**Status:** ✅ FULLY COVERED

| Action | Endpoint | Status |
|--------|----------|--------|
| Get all plans | `GET /api/plans` | ✅ |
| Get all tiers | `GET /api/tiers` | ✅ |
| Subscribe | `POST /api/memberships` | ✅ |
| Get current membership | `GET /api/memberships/{userId}` | ✅ |
| Upgrade tier | `PUT /api/memberships/{id}/upgrade` | ✅ |
| Downgrade tier | `PUT /api/memberships/{id}/downgrade` | ✅ |
| Cancel | `PUT /api/memberships/{id}/cancel` | ✅ |
| Track expiry | `endsAt` field in membership response | ✅ |

**Edge cases handled:**
- Can't subscribe twice while active
- Can only upgrade to higher rank
- Can only downgrade to lower rank
- Can't renew cancelled membership

---

## Requirement 4: Membership Tiers (Auto-Progression)

**PDF Says:** Users move through tiers based on:
- Number of Orders more than X
- Total Order value in a month
- User belonging to a certain cohort

**Status:** ⚠️ PARTIAL (2 of 3 criteria implemented)

| Criteria | Implemented? | Where |
|----------|--------------|-------|
| Min total orders | ✅ | `Tier.Criteria.minOrders` |
| Min monthly spend | ✅ | `Tier.Criteria.minMonthlySpend` |
| Cohort-based | ❌ MISSING | Need cohort field in criteria |

**Current tier evaluation in `MembershipService.evaluateTier():`**
```java
return store.tiers.values().stream()
    .sorted((a, b) -> Integer.compare(b.rank(), a.rank()))
    .filter(t -> stat.totalOrders() >= t.criteria().minOrders())
    .filter(t -> stat.thisMonthSpent() >= t.criteria().minMonthlySpend())
    .findFirst()
    .orElse(store.tiers.get(1L));
```

**Missing:** No cohort check. Carol is "VIP" cohort but that's not used in tier evaluation.

**Also missing:** Auto-tier-change on order placement. Right now we have:
- `POST /api/users/{id}/orders` → records order + evaluates tier → returns suggested tier
- But the membership's tier is NOT automatically updated — user must call upgrade/downgrade manually

The PDF says "Users move through tiers" which implies automatic progression. Should auto-upgrade/downgrade when order crosses threshold.

---

## Bonus: Evaluation Criteria

**PDF Says:**
1. Abstractions created
2. Entity design
3. Extensibility and modularity
4. Best practices for Java
5. Bonus for concurrency thinking

### Assessment:

| Criteria | Score | Notes |
|----------|-------|-------|
| Abstractions | ✅ Good | Service/Handler/Data separation. Repository interfaces implicit (could add explicit interfaces). |
| Entity Design | ✅ Good | Clean POJOs. Separate enums. Nested Criteria class in Tier is nice. |
| Extensibility | ✅ Good | Benefits are typed+configurable. Tier criteria is structured. Easy to add new benefit types. |
| Modularity | ✅ Good | Service + Handler + Data are decoupled. Could be wired differently. |
| Best Practices | ⚠️ Okay | Could use records for DTOs. Some minor things (magic numbers in seed). |
| Concurrency | ⚠️ Partial | ConcurrentHashMap used. No explicit synchronization on critical sections (upgrade/downgrade could race). |

---

## What's Actually Missing

1. **Cohort-based tier assignment** — User.cohort exists but isn't checked in tier evaluation
2. **Automatic tier progression** — Order recording suggests tier but doesn't mutate membership
3. **Concurrent safety** — `upgrade()`, `downgrade()`, `cancel()` not synchronized. Two threads could both upgrade simultaneously causing inconsistent state
4. **Membership expiry handling** — `isActive()` checks `endsAt` but there's no background job to flip EXPIRED status
5. **Auto-renewal** — Field exists but never acted upon (no scheduled executor)
6. **Plan-specific benefits** — Benefits tied only to tier, not (plan × tier) combo

## Recommendations

1. Add cohort to `Tier.Criteria` and check in `evaluateTier()`
2. Auto-apply tier changes when `recordOrder()` crosses thresholds (or add explicit endpoint)
3. Add `synchronized` blocks on membership mutation operations
4. Add a background thread to mark expired memberships
5. Wire auto-renewal scheduler
6. Consider separating `PlanBenefit` and `TierBenefit` if plan-specific perks are needed
