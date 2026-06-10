# Complete System Walkthrough — From Main.java to Response

## Part 1: The Big Picture

When you type `java -cp out com.firstclub.membership.Main`, here's exactly what happens:

```
┌─────────────┐
│    Main     │  ← Entry point. Zero magic. Just manual wiring.
└──────┬──────┘
       │
       │ creates
       ▼
┌─────────────┐
│    Store    │  ← All data lives here. Think of it as an in-memory database.
└──────┬──────┘
       │ injected into
       ▼
┌─────────────────────┐
│  MembershipService  │  ← All business logic lives here. No HTTP, no storage details.
└──────┬──────────────┘
       │ injected into
       ▼
┌──────────────────────────────────────────────────────────────┐
│  HttpServer  ←  PlanHandler │ TierHandler │ MembershipHandler │ UserHandler
│              ←  Each handler maps one URL prefix to one action
└──────────────────────────────────────────────────────────────┘
```

---

## Part 2: Detailed Component Diagram

```mermaid
graph TD
    Main[Main.java<br/>Entry Point] --> Store[data.Store]
    Main --> MS[service.MembershipService]
    Main --> Sched[service.Scheduler]
    Main --> Server[com.sun.net.httpserver.HttpServer]
    
    Store --> Users[(users<br/>ConcurrentHashMap&lt;Long, User&gt;)]
    Store --> Plans[(plans<br/>ConcurrentHashMap&lt;Long, Plan&gt;)]
    Store --> Tiers[(tiers<br/>ConcurrentHashMap&lt;Long, Tier&gt;)]
    Store --> Mems[(memberships<br/>ConcurrentHashMap&lt;Long, Membership&gt;)]
    Store --> Stats[(stats<br/>ConcurrentHashMap&lt;Long, Stats&gt;)]
    
    MS --> Store
    Sched --> MS
    
    Server --> PH[handler.PlanHandler<br/>GET /api/plans]
    Server --> TH[handler.TierHandler<br/>GET /api/tiers]
    Server --> MH[handler.MembershipHandler<br/>POST/GET/PUT memberships]
    Server --> UH[handler.UserHandler<br/>GET stats / POST orders]
    
    PH --> MS
    TH --> MS
    MH --> MS
    UH --> MS
    
    subgraph Models
        U[model.User<br/>who the person is]
        P[model.Plan<br/>what they pay for]
        T[model.Tier<br/>what they get]
        M[model.Membership<br/>the active subscription]
        S[model.Stats<br/>their purchase history]
        B[model.Benefit<br/>a specific perk]
    end
    
    Users --> U
    Plans --> P
    Tiers --> T
    Mems --> M
    Stats --> S
    T --> B
```

---

## Part 3: Request Flow — What Happens When You Hit an API

### Example: `curl -X POST http://localhost:8080/api/memberships -d '{"userId":1,"planId":1,"tierId":1}'`

```
Step 1: HttpServer receives the request
        │
        │ routes by URL prefix "POST /api/memberships"
        ▼
Step 2: MembershipHandler.handle() is called
        │
        │ catches any exceptions, converts to HTTP status codes
        │   IllegalArgumentException → 400
        │   IllegalStateException    → 409
        │   everything else          → 500
        ▼
Step 3: MembershipHandler.route() dispatches to create()
        │
        │ parses JSON body: {"userId":1,"planId":1,"tierId":1}
        │ validates all required fields exist
        ▼
Step 4: MembershipService.subscribe(1, 1, 1, false)
        │
        │ 4.1 Looks up user in Store.users map
        │ 4.2 Looks up plan in Store.plans map
        │ 4.3 Looks up tier in Store.tiers map
        │ 4.4 Checks tier eligibility (orders, spend, cohort)
        │ 4.5 Checks no active membership already exists
        │ 4.6 Calculates end date: now + 1 month (since Starter is MONTHLY)
        │ 4.7 Creates Membership object
        │ 4.8 Stores it in Store.memberships map
        ▼
Step 5: Response flows back
        │
        │ MembershipHandler.toJson() formats as JSON string
        │ HttpServer sends it back with 200 OK
        ▼
        {"id":1,"userId":1,"planId":1,"tierId":1,
         "status":"ACTIVE","startedAt":"2026-06-10...","endsAt":"2026-07-10...","autoRenew":false}
```

---

## Part 4: Tier Progression Flow — Auto-Promote on Order

### Example: User makes a purchase, crosses threshold for next tier

```
Step 1: User places order → POST /api/users/1/orders {"amount":200}
        │
        ▼
Step 2: UserHandler.recordOrder() → MembershipService.recordOrder(1, 200.0)
        │
        │ 2.1 Finds or creates Stats for user 1 in Store.stats
        │     Stats.addOrder(200.0) — thread-safe AtomicInteger/DoubleAdder update
        │     totalOrders: 8 → 9
        │     totalSpent: 1200.0 → 1400.0
        │     thisMonthOrders: 3 → 4
        │     thisMonthSpent: 450.0 → 650.0
        │
        │ 2.2 Finds current active Membership for user 1
        │     Currently on Silver tier (tierId=1, rank=1)
        │
        │ 2.3 Calls evaluateTier(1) — checks all criteria:
        │     totalOrders(9) >= Gold.minOrders(5)? YES
        │     thisMonthSpent(650) >= Gold.minMonthlySpend(500)? YES
        │     cohort(WELCOME2024) matches Gold.cohort(null)? YES (null = any)
        │     → qualifies for Gold!
        │
        │     Also checks Platinum:
        │     totalOrders(9) >= Platinum.minOrders(15)? NO
        │     → doesn't qualify
        │
        │     Winner: Gold (rank 2)
        │
        │ 2.4 Compares evaluated tier (Gold, rank 2) with current tier (Silver, rank 1)
        │     2 > 1 → PROMOTE!
        │
        │ 2.5 Inside synchronized(membership) block:
        │     membership.tierId(2)  // switches to Gold
        │
        ▼
Step 3: Response
        {
          "userId": 1,
          "orderAmount": 200.0,
          "evaluatedTier": {"id":2,"name":"Gold"}
        }
```

### Downgrade Path (Same Flow, Opposite Direction)

If the user's monthly spend drops below their tier's minimum:

```
evaluateTier() returns Silver (rank 1)
current tier is Gold (rank 2)
1 < 2 → DEMOTE to Silver
membership.tierId(1)
```

The system checks both directions every time an order is recorded.

---

## Part 5: Background Jobs

The `Scheduler` runs every 30 seconds in a daemon thread:

```
Every 30 seconds:
    │
    ├─→ expireMemberships()
    │      For each membership where status=ACTIVE and endsAt < now:
    │          synchronized(membership) {
    │              recheck still active + expired (double-check pattern)
    │              status = EXPIRED
    │          }
    │
    └─→ processAutoRenewals()
           For each membership where status=ACTIVE and autoRenew=true and endsAt < now+1day:
               synchronized(membership) {
                   recheck conditions
                   renew(membershipId) — extends endsAt by plan cycle
               }
```

---

## Part 6: Every Entity Explained

### `User` — Who is this person?

```java
public class User {
    private Long id;           // Unique identifier
    private String name;       // Display name
    private String email;      // Contact
    private LocalDateTime joinedAt;  // When they signed up
    private String cohort;     // Group tag: "WELCOME2024", "VIP", "EMPLOYEE"
}
```

**Why it exists:** Every membership belongs to someone. The cohort field drives tier eligibility — a VIP user might skip straight to a special VIP tier regardless of order count.

**Real-world analogy:** Like a customer profile in Amazon. You have an account, you belong to groups (Prime Student, Prime Military), and your group determines what offers you see.

---

### `Plan` — What do they pay?

```java
public class Plan {
    private Long id;
    private String name;        // "Starter", "Growth", "Pro"
    private BillingCycle cycle; // MONTHLY / QUARTERLY / YEARLY
    private BigDecimal price;   // $9.99, $24.99, $79.99
    private String currency;    // USD
    private boolean active;     // Can new users subscribe?
}
```

**Why it exists:** Separates billing from benefits. Two users on different plans (Starter vs Pro) can both be Gold tier and get the same perks, but they paid differently. Also enables plan retirement (active=false) without affecting existing subscribers.

**Real-world analogy:** Netflix plans — Basic ($6.99), Standard ($15.49), Premium ($22.99). Same content library, different price points.

---

### `Tier` — What do they get?

```java
public class Tier {
    private Long id;
    private String name;        // "Silver", "Gold", "Platinum", "VIP"
    private int rank;           // 1, 2, 3, 4 (higher = better)
    private Criteria criteria;  // How to qualify
    private List<Benefit> benefits;  // What they unlock
}
```

**Why it exists:** Tiers separate qualification from the subscription itself. You subscribe to a Plan (pay money) but your Tier (get perks) is earned through activity. This creates a gamification loop — spend more, unlock more.

**The Criteria object:**
```java
class Criteria {
    int minOrders;        // Lifetime total orders needed
    double minMonthlySpend;  // Minimum spent THIS month
    String cohort;        // null = any cohort allowed
}
```

**Real-world analogy:** Airline status tiers. United Premier Silver (25K miles), Gold (50K), Platinum (75K), 1K (100K). You buy tickets (Plan) but your status tier determines lounge access, upgrades, priority boarding (Benefits).

---

### `Benefit` — A specific perk

```java
public class Benefit {
    private BenefitType type;   // FREE_DELIVERY, EXTRA_DISCOUNT, etc.
    private String config;      // "threshold=50", "percent=10", "response_minutes=30"
}
```

**Why it exists:** Benefits need to be configurable without code changes. The `type` tells the system what kind of perk this is. The `config` string holds parameters. When the checkout flow asks "does this user get free delivery?" it looks at their active benefits and parses the config.

**Why config is a String, not typed fields:** Because each benefit type has different parameters. FREE_DELIVERY needs a minimum order threshold. EXTRA_DISCOUNT needs a percentage. PRIORITY_SUPPORT needs a response time. A String with key=value pairs is the simplest way to make this extensible without changing the schema.

**Real-world analogy:** AWS IAM policies — `Action: s3:GetObject`, `Resource: arn:aws:s3:::mybucket/*`. The policy type defines the behavior, the parameters configure it.

---

### `Membership` — The actual subscription

```java
public class Membership {
    private Long id;
    private Long userId;           // Who
    private Long planId;           // What they paid for
    private Long tierId;           // What they currently get
    private MembershipStatus status;   // ACTIVE / CANCELLED / EXPIRED
    private LocalDateTime startedAt;
    private LocalDateTime endsAt;      // When it expires
    private boolean autoRenew;         // Extend automatically?
    private LocalDateTime cancelledAt; // When they cancelled (kept until endsAt)
}
```

**Why it exists:** This is the contract. It links a User + Plan + Tier together with a time window. The status field drives the lifecycle:

```
ACTIVE    → user has access to benefits
CANCELLED → user chose to end it, but keeps benefits until endsAt
EXPIRED   → past endsAt, no more benefits
```

**Why separate status from dates:** Because cancellation is a user action but expiry is time-based. A user can cancel on June 1st but their plan runs until June 30th. During that window they're CANCELLED but still have access.

**Real-world analogy:** Gym membership. You sign up (subscribe), get a membership card. You can cancel anytime but your access lasts until the end of the billing period. If you don't pay, it expires.

---

### `Stats` — Purchase history

```java
public class Stats {
    private final Long userId;
    private final AtomicInteger totalOrders;
    private final DoubleAdder totalSpent;
    private final AtomicInteger monthOrders;
    private final DoubleAdder monthSpent;
    private volatile YearMonth currentMonth;
}
```

**Why it exists:** Tier evaluation needs data. The system tracks both lifetime totals (for cumulative tiers) and monthly figures (for spend-based thresholds). 

**Why AtomicInteger/DoubleAdder instead of plain int/double:** Because orders can arrive concurrently from multiple API calls. Two threads placing orders for the same user at the same time would lose updates with `count++`. Atomics guarantee correctness.

**Why YearMonth tracking:** "This month" is not a rolling 30-day window — it's calendar-month based. If a user spends $500 on May 31st, that's May's spending. On June 1st, the monthly counter resets to 0. Without the YearMonth check, the counter would keep growing forever.

**Real-world analogy:** Credit card statement. You have a lifetime total spent, but your "this month's spending" resets on the 1st of each month for reward calculations.

---

### `MembershipStatus` (enum) — Lifecycle states

```java
public enum MembershipStatus { ACTIVE, CANCELLED, EXPIRED }
```

**Why an enum:** Prevents invalid states. You can't accidentally set status to `"CANCLED"` (typo). The compiler enforces valid values.

**State machine:**
```
                  ┌─→ CANCELLED (user action)
ACTIVE ──[time]───┤
                  └─→ EXPIRED (automatic, past end date)
```

---

### `BillingCycle` (enum) — Plan duration

```java
public enum BillingCycle { MONTHLY, QUARTERLY, YEARLY }
```

**Why an enum:** Same reason as above — prevents invalid cycles. Also enables `switch` expressions:
```java
var endsAt = switch (plan.cycle()) {
    case MONTHLY  -> now.plusMonths(1);
    case QUARTERLY -> now.plusMonths(3);
    case YEARLY   -> now.plusYears(1);
};
```

---

### `BenefitType` (enum) — Categories of perks

```java
public enum BenefitType {
    FREE_DELIVERY,
    EXTRA_DISCOUNT,
    EXCLUSIVE_DEALS,
    PRIORITY_SUPPORT
}
```

**Why an enum:** The checkout system can switch on this to apply the right logic:
```java
switch (benefit.type()) {
    case FREE_DELIVERY    -> applyDeliveryDiscount(parseThreshold(config));
    case EXTRA_DISCOUNT   -> applyPercentageOff(parsePercent(config));
    case EXCLUSIVE_DEALS  -> showEarlyAccessBanner();
    case PRIORITY_SUPPORT -> routeToPriorityQueue();
}
```

Adding a new benefit type means adding one line here and one case in the checkout handler.

---

## Part 7: Concurrency Model

```
┌─────────────────────────────────────────────────────────┐
│                    HTTP Thread Pool (10 threads)         │
│  ┌────────┐  ┌────────┐  ┌────────┐  ┌────────┐        │
│  │Thread 1│  │Thread 2│  │Thread 3│  │Thread 4│ ...    │
│  └───┬────┘  └────┬───┘  └───┬────┘  └───┬────┘        │
│      │            │          │           │              │
│      └────────────┴──────────┴───────────┘              │
│                     │                                    │
│                     ▼                                    │
│  ┌─────────────────────────────────────┐                 │
│  │  ConcurrentHashMap (Store.memberships)│                │
│  │  • Multiple threads can READ safely   │                │
│  │  • WRITE is fine too (CHM handles it) │                │
│  │  • BUT: read-modify-write on same     │                │
│  │    Membership object needs locking    │                │
│  └─────────────────────────────────────┘                 │
│                     │                                    │
│      ┌──────────────┼──────────────┐                    │
│      ▼              ▼              ▼                    │
│  ┌────────┐    ┌────────┐    ┌────────┐                │
│  │sync(m1)│    │sync(m2)│    │sync(m3)│                │
│  │Upgrade │    │Cancel  │    │Renew   │                │
│  │User A  │    │User B  │    │User C  │                │
│  └────────┘    └────────┘    └────────┘                │
│                                                          │
│  User A's upgrade blocks User A's cancel — same object   │
│  User A's upgrade does NOT block User B's cancel         │
│                                                          │
└─────────────────────────────────────────────────────────┘

┌─────────────────────────────────────────────────────────┐
│              Background Daemon Thread (Scheduler)        │
│  ┌─────────────────────────────────────────────┐        │
│  │  Every 30 seconds:                           │        │
│  │  1. expireMemberships()                      │        │
│  │  2. processAutoRenewals()                    │        │
│  │                                              │        │
│  │  Both iterate all memberships and may        │        │
│  │  synchronize on individual objects           │        │
│  │  (won't block HTTP threads unless collision) │        │
│  └─────────────────────────────────────────────┘        │
└─────────────────────────────────────────────────────────┘
```

---

## Part 8: Design Decisions Summary

| Decision | Why |
|----------|-----|
| **No Spring** | Pure Java shows understanding without framework magic |
| **No Database** | In-memory keeps it runnable with zero setup |
| **ConcurrentHashMap** | Thread-safe by default, scales reads |
| **Per-object locking** | Fine-grained: only same membership blocks, not the whole system |
| **String configs** | Flexible — no schema changes when adding new benefit parameters |
| **Separate Plan + Tier** | Billing and rewards are orthogonal concerns |
| **Atomic counters in Stats** | Concurrent orders don't lose updates |
| **YearMonth rollover** | "This month" means calendar month, not rolling window |
| **Manual DI in Main** | Dependencies are explicit, testable, swappable |

---

## Part 9: Complete File Map

```
src/com/firstclub/membership/
│
├── Main.java                          # Wires everything, starts server + scheduler
│
├── data/
│   └── Store.java                     # 5 ConcurrentHashMaps + seed data + sequences
│       • users, plans, tiers, memberships, stats
│       • AtomicLong counters for IDs
│       • Seed data for demo (3 plans, 4 tiers, 3 users with stats)
│
├── service/
│   ├── MembershipService.java         # Business logic (250 lines)
│   │   • subscribe, upgrade, downgrade, cancel, renew
│   │   • evaluateTier, benefitsForUser
│   │   • expireMemberships, processAutoRenewals
│   │   • validateTierEligibility
│   │
│   └── Scheduler.java                 # Background daemon thread
│       • Runs every 30 seconds
│       • Calls expire + auto-renew on MembershipService
│
├── handler/
│   ├── Base.java                      # Abstract HTTP handler
│   │   • Exception → HTTP status mapping
│   │   • JSON response helpers
│   │   • Request body reading
│   │   • Path variable parsing
│   │   • Simple JSON parser
│   │
│   ├── PlanHandler.java               # GET /api/plans, GET /api/plans/{id}
│   ├── TierHandler.java               # GET /api/tiers
│   ├── MembershipHandler.java         # All membership endpoints
│   └── UserHandler.java               # GET stats, POST orders
│
└── model/
    ├── User.java                       # Identity + cohort
    ├── Plan.java                       # Pricing + billing cycle
    ├── Tier.java                       # Rank + Criteria + Benefits
    ├── Membership.java                 # Active subscription contract
    ├── Stats.java                      # Thread-safe order tracking
    ├── Benefit.java                    # Typed perk with config string
    ├── BillingCycle.java               # MONTHLY / QUARTERLY / YEARLY
    ├── MembershipStatus.java           # ACTIVE / CANCELLED / EXPIRED
    └── BenefitType.java                # FREE_DELIVERY / EXTRA_DISCOUNT / etc.
```
