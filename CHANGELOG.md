# Change Log — FirstClub Membership System

## Initial Requirements (from PDF)

- 3 subscription plans (Monthly/Quarterly/Yearly) with pricing
- Tiered benefits (free delivery, % discount, exclusive deals, priority support)
- Configurable per tier
- Subscribe, upgrade, downgrade, cancel
- Track expiry
- Tier progression based on: order count, monthly spend, user cohort
- Runnable, demo-able, functional APIs
- Evaluated on: abstractions, entity design, extensibility, modularity, Java best practices, concurrency

---

## Version 1 — Initial Build

### Architecture
- Pure Java 17 — no Maven, no Spring, no external dependencies
- JDK built-in `com.sun.net.httpserver.HttpServer` for HTTP
- In-memory data via `ConcurrentHashMap` + `AtomicLong` sequences
- Manual dependency wiring in `Main.java`

### Domain Models
- `Plan` — id, name, billing cycle, price, currency, active flag
- `Tier` — id, name, rank, criteria (minOrders, minMonthlySpend), benefits list
- `Membership` — id, userId, planId, tierId, status, start/end dates, autoRenew
- `User` — id, name, email, joinedAt, cohort
- `Stats` — userId, totalOrders, totalSpent, thisMonthOrders, thisMonthSpent
- `Benefit` — type (enum) + config string
- Enums: `BillingCycle`, `MembershipStatus`, `BenefitType`

### Seed Data
- 3 plans: Starter ($9.99/mo), Growth ($24.99/qtr), Pro ($79.99/yr)
- 3 tiers: Silver (0/0), Gold (5/$500), Platinum (15/$1500)
- 3 demo users: Alice (WELCOME2024, 8 orders), Bob (WELCOME2024, 2 orders), Carol (VIP, 20 orders)

### APIs
```
GET  /api/plans              → list active plans
GET  /api/plans/{id}         → get plan detail
GET  /api/tiers              → list all tiers
POST /api/memberships        → subscribe (userId, planId, tierId, autoRenew)
GET  /api/memberships/{uid}  → current membership
PUT  /api/memberships/{id}/upgrade    → upgrade tier
PUT  /api/memberships/{id}/downgrade  → downgrade tier
PUT  /api/memberships/{id}/cancel     → cancel subscription
PUT  /api/memberships/{id}/renew      → manual renew
GET  /api/memberships/{uid}/benefits  → active benefits
GET  /api/users/{id}/stats            → order stats
POST /api/users/{id}/orders           → record order + evaluate tier
POST /api/orders                      → record order (legacy)
```

---

## Version 2 — Gap Fixes (Validation Against PDF)

### Added
- **Cohort-based tier criteria** — `Tier.Criteria.cohort` field
- **VIP tier** (rank 4) requiring `"VIP"` cohort, with 25% discount + 15-min priority support
- **Tier eligibility validation** on subscribe/upgrade/downgrade
- **Auto-tier progression** — `recordOrder()` evaluates and auto-upgrades membership
- **Concurrency safety** — `synchronized` on `upgrade`, `downgrade`, `cancel`, `renew`, `recordOrder`
- **Background scheduler** — `ScheduledExecutorService` every 30s
  - `expireMemberships()` — flips ACTIVE → EXPIRED when past end date
  - `processAutoRenewals()` — extends memberships with `autoRenew=true`

### Modified
- `evaluateTier()` now filters by cohort in addition to orders + spend
- `Store.seedUsers()` — fixed map key mismatch (was putting by entity id after calling nextUser())

---

## Version 3 — Critic Round Fixes

### Bug Fixes

| Issue | Fix |
|-------|-----|
| `Stats.addOrder()` not thread-safe — `totalOrders++` loses concurrent updates | Replaced `int`/`double` with `AtomicInteger` + `DoubleAdder` |
| Monthly counters accumulate forever | Added `YearMonth` tracking — resets month counters when month changes |
| `renew()` extends from `now`, cheating early renewals | Changed to `max(endsAt, now).plusXxx()` |
| `cancel()` allows cancelling EXPIRED/CANCELLED again | Guard: only allow cancelling `ACTIVE` memberships |
| Negative order amounts accepted | Validation: `amount <= 0` → `IllegalArgumentException` |
| Missing JSON keys cause NPE → 500 | Added `requireLong()` / `parseAmount()` with explicit null checks → 400 |

### Concurrency Improvements

| Issue | Fix |
|-------|-----|
| Global `synchronized(this)` serialized ALL users | Replaced with per-membership `synchronized(membership)` — only same membership blocks |
| `recordOrder()` read-eval-write race on membership | Wrapped read-check-mutate in `synchronized(membership)` |
| `expireMemberships()` double-check after acquiring lock | Re-checks status + end date inside sync block |

### Design Improvements

| Issue | Fix |
|-------|-----|
| No automatic tier downgrade | `recordOrder()` now adjusts tier bidirectionally — promotes if qualified, demotes if fallen below |
| `subscribe()` null param NPE | Explicit null checks before any logic |
| Handlers duplicated `parseSimpleJson` | Moved to `Base` class |

---

## Final State

### Files (17 total)
```
src/com/firstclub/membership/
├── Main.java                          # Entry point, wires everything
├── model/
│   ├── Plan.java                      # Subscription plan
│   ├── Tier.java                      # Membership tier + nested Criteria
│   ├── Membership.java                # Active subscription
│   ├── User.java                      # Platform user
│   ├── Stats.java                     # Order statistics (thread-safe)
│   ├── Benefit.java                   # Perk with config
│   ├── BillingCycle.java              # MONTHLY / QUARTERLY / YEARLY
│   ├── MembershipStatus.java          # ACTIVE / CANCELLED / EXPIRED
│   └── BenefitType.java               # FREE_DELIVERY / EXTRA_DISCOUNT / EXCLUSIVE_DEALS / PRIORITY_SUPPORT
├── data/
│   └── Store.java                     # In-memory ConcurrentHashMaps + seed data
├── service/
│   ├── MembershipService.java         # All business logic
│   └── Scheduler.java                 # Background expiry + auto-renewal
├── handler/
│   ├── Base.java                      # Common HTTP plumbing + JSON helpers
│   ├── PlanHandler.java               # GET /api/plans
│   ├── TierHandler.java               # GET /api/tiers
│   ├── MembershipHandler.java         # Subscriptions CRUD + actions
│   └── UserHandler.java               # Stats + order recording
```

### Build & Run
```bash
javac -d out $(find src -name "*.java")
java -cp out com.firstclub.membership.Main
# Server starts on http://localhost:8080
```

### Test
```bash
curl http://localhost:8080/api/plas
curl http://localhost:8080/api/tiers
curl -X POST http://localhost:8080/api/memberships -d '{"userId":1,"planId":1,"tierId":1}'
curl -X POST http://localhost:8080/api/users/1/orders -d '{"amount":200}'
curl http://localhost:8080/api/memberships/1
```

### Coverage Summary

| PDF Requirement | Status |
|-----------------|--------|
| Monthly/Quarterly/Yearly plans | ✅ |
| Pricing per plan | ✅ |
| Free delivery | ✅ Configurable per tier |
| Extra X% discount | ✅ Configurable per tier |
| Exclusive deals + early access | ✅ |
| Priority support | ✅ On Platinum/VIP |
| Configurable per tier | ✅ Via `Benefit.config` strings |
| Get plans + tiers | ✅ |
| Subscribe to plan + tier | ✅ |
| Upgrade tier | ✅ Manual + auto |
| Downgrade tier | ✅ Manual + auto |
| Cancel subscription | ✅ |
| Track membership + expiry | ✅ |
| Tier by order count | ✅ |
| Tier by monthly spend | ✅ |
| Tier by cohort | ✅ |
| Runnable + demo-able | ✅ |
| Functional APIs | ✅ |
| Abstractions | ✅ Service/Handler/Data separation |
| Entity design | ✅ Clean POJOs, proper types |
| Extensibility | ✅ Typed benefits, criteria object |
| Modularity | ✅ Separate concerns, manual DI |
| Best practices | ✅ Input validation, error handling |
| Concurrency | ✅ Thread-safe collections, per-entity locking |
