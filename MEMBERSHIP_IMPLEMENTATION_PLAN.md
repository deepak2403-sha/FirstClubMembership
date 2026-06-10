# Membership Program - Implementation Plan

## 1. Overview

Build a tiered subscription-based membership system for **FirstClub** with configurable plans, benefits, and tier progression logic. The system should expose functional REST APIs and be runnable/demo-able.

---

## 2. Tech Stack

| Layer | Technology |
|-------|-----------|
| Language | Java 17+ |
| HTTP Server | Java built-in `com.sun.net.httpserver.HttpServer` |
| JSON | Jackson (minimal external dependency) |
| Database | H2 in-memory (JDBC) |
| Testing | JUnit 5 |
| Build | Maven (plain, no Spring plugin) |
| DI / Wiring | Manual constructor injection / Factory pattern |

---

## 3. Domain Model

### 3.1 Core Entities

```
┌─────────────────┐     ┌──────────────────────┐     ┌─────────────────┐
│   User          │────▶│  Membership          │◄────│ MembershipPlan  │
│  - id           │  1:1 │  - id                │  M:1 │  - id           │
│  - name         │      │  - userId            │      │  - name         │
│  - email        │      │  - planId            │      │  - billingCycle │
│  - joinDate     │      │  - tierId            │      │  - price        │
│  - cohort       │      │  - status            │      │  - currency     │
└─────────────────┘      │  - startDate         │      │  - isActive     │
                         │  - endDate           │      └─────────────────┘
                         │  - autoRenew         │               ▲
                         └──────────────────────┘               │
                                    ▲                          │
                                    │                          │
                                    │                    ┌─────┴───────────┐
                                    │                    │  BenefitConfig  │
                                    │                    │  - id           │
                                    │                    │  - planId       │
                                    │                    │  - benefitType  │
                                    │                    │  - configJson   │
                                    │                    └─────────────────┘
                                    │
                             ┌──────┴──────────┐
                             │  MembershipTier │
                             │  - id           │
                             │  - name         │
                             │  - rank         │
                             │  - criteriaJson │
                             │  - benefits[]   │
                             └─────────────────┘
```

### 3.2 Entity Details

#### `User`
```java
public class User {
    private Long id;
    private String name;
    private String email;
    private LocalDateTime joinDate;
    private String cohort; // e.g., "WELCOME2024", "VIP"
    
    // getters, setters, constructor
}
```

#### `MembershipPlan`
```java
public class MembershipPlan {
    private Long id;
    private String name; // "Basic", "Premium"
    private BillingCycle cycle; // MONTHLY, QUARTERLY, YEARLY
    private BigDecimal price;
    private String currency;
    private boolean active;
    private List<BenefitConfig> benefits;
    
    // getters, setters, constructor
}
```

#### `MembershipTier`
```java
public class MembershipTier {
    private Long id;
    private String name; // SILVER, GOLD, PLATINUM
    private Integer rank; // 1, 2, 3 (higher = better)
    private String criteriaJson; // JSON: {"minOrders": 5, "minMonthlyValue": 1000}
    private List<String> benefits; // benefit keys
    
    // getters, setters, constructor
}
```

#### `Membership` (Aggregate Root)
```java
public class Membership {
    private Long id;
    private Long userId;
    private Long planId;
    private Long tierId;
    private MembershipStatus status; // ACTIVE, UPGRADED, DOWNGRADED, CANCELLED, EXPIRED
    private LocalDateTime startDate;
    private LocalDateTime endDate;
    private boolean autoRenew;
    private LocalDateTime cancelledAt;
    private Long version; // Optimistic locking for concurrent updates
    
    // getters, setters, constructor
}
```

#### `BenefitConfig` (Configurable Benefits)
```java
public class BenefitConfig {
    private Long id;
    private Long planId;
    private BenefitType type; // FREE_DELIVERY, PERCENTAGE_DISCOUNT, EXCLUSIVE_DEALS, PRIORITY_SUPPORT
    private String configJson; // {"threshold": 500, "discountPercent": 10}
    
    // getters, setters, constructor
}
```

#### `OrderStats` (For Tier Calculation)
```java
public class OrderStats {
    private Long id;
    private Long userId;
    private Integer totalOrders;
    private BigDecimal totalOrderValue;
    private Integer monthlyOrderCount;
    private BigDecimal monthlyOrderValue;
    private YearMonth lastCalculatedMonth;
    private LocalDateTime lastUpdated;
    
    // getters, setters, constructor
}
```

---

## 4. API Design

### 4.1 Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/plans` | List all active membership plans |
| GET | `/api/plans/{id}` | Get plan details with benefits |
| GET | `/api/tiers` | List all membership tiers with criteria |
| POST | `/api/memberships` | Subscribe to a plan + tier |
| GET | `/api/memberships/{userId}` | Get current membership details |
| PUT | `/api/memberships/{id}/upgrade` | Upgrade to higher tier |
| PUT | `/api/memberships/{id}/downgrade` | Downgrade to lower tier |
| PUT | `/api/memberships/{id}/cancel` | Cancel subscription |
| PUT | `/api/memberships/{id}/renew` | Manual renewal |
| GET | `/api/memberships/{userId}/benefits` | Get active benefits for user |
| POST | `/api/orders` | Simulate order (triggers tier re-evaluation) |
| GET | `/api/users/{id}/stats` | Get user order stats |

### 4.2 Request/Response Examples

**Subscribe:**
```json
POST /api/memberships
{
  "userId": 1,
  "planId": 2,
  "tierId": 1,
  "autoRenew": true
}
```

**Get Membership:**
```json
GET /api/memberships/1
{
  "id": 10,
  "userId": 1,
  "plan": {
    "name": "Premium",
    "cycle": "MONTHLY",
    "price": 29.99
  },
  "tier": {
    "name": "GOLD",
    "rank": 2
  },
  "status": "ACTIVE",
  "startDate": "2024-01-01T00:00:00",
  "endDate": "2024-02-01T00:00:00",
  "autoRenew": true,
  "benefits": [
    {"type": "FREE_DELIVERY", "config": {"threshold": 0}},
    {"type": "PERCENTAGE_DISCOUNT", "config": {"discountPercent": 15}}
  ]
}
```

---

## 5. Business Logic

### 5.1 Tier Progression Engine

```java
@Service
public class TierEvaluationService {
    
    public MembershipTier evaluateTier(User user, OrderStats stats) {
        List<MembershipTier> tiers = tierRepo.findAllByOrderByRankDesc();
        
        for (MembershipTier tier : tiers) {
            TierCriteria criteria = parseCriteria(tier.getCriteriaJson());
            
            boolean qualifies = 
                stats.getTotalOrders() >= criteria.getMinOrders() &&
                stats.getMonthlyOrderValue().compareTo(criteria.getMinMonthlyValue()) >= 0;
                // Check cohort if specified
            
            if (qualifies) return tier;
        }
        
        return defaultTier; // SILVER
    }
}
```

### 5.2 Subscription Lifecycle

```
[CREATE] ──▶ ACTIVE ──▶ [EXPIRY] ──▶ EXPIRED
                 │
                 ├──▶ [UPGRADE] ──▶ ACTIVE (new tier)
                 │
                 ├──▶ [DOWNGRADE] ──▶ ACTIVE (new tier)
                 │
                 └──▶ [CANCEL] ──▶ CANCELLED (till endDate)
```

### 5.3 Concurrency Handling

- **Optimistic Locking**: `version` field on `Membership` with `UPDATE ... WHERE id = ? AND version = ?` prevents lost updates
- **Atomic Operations**: JDBC transactions with proper isolation levels
- **Background Jobs**: `ScheduledExecutorService` for periodic auto-renewal and tier re-evaluation

---

## 6. Database Schema (H2 in-memory JDBC)

```sql
-- Users
CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(255),
    email VARCHAR(255) UNIQUE,
    join_date TIMESTAMP,
    cohort VARCHAR(50)
);

-- Plans
CREATE TABLE membership_plans (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100),
    billing_cycle VARCHAR(20), -- MONTHLY, QUARTERLY, YEARLY
    price DECIMAL(10,2),
    currency VARCHAR(3) DEFAULT 'USD',
    active BOOLEAN DEFAULT TRUE
);

-- Tiers
CREATE TABLE membership_tiers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50),
    rank INT,
    criteria_json TEXT,
    benefits_json TEXT
);

-- Memberships
CREATE TABLE memberships (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNIQUE,
    plan_id BIGINT,
    tier_id BIGINT,
    status VARCHAR(20),
    start_date TIMESTAMP,
    end_date TIMESTAMP,
    auto_renew BOOLEAN DEFAULT FALSE,
    cancelled_at TIMESTAMP,
    version BIGINT DEFAULT 0,
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (plan_id) REFERENCES membership_plans(id),
    FOREIGN KEY (tier_id) REFERENCES membership_tiers(id)
);

-- Benefit Configs
CREATE TABLE benefit_configs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id BIGINT,
    benefit_type VARCHAR(50),
    config_json TEXT,
    FOREIGN KEY (plan_id) REFERENCES membership_plans(id)
);

-- Order Stats
CREATE TABLE order_stats (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNIQUE,
    total_orders INT DEFAULT 0,
    total_order_value DECIMAL(15,2) DEFAULT 0,
    monthly_order_count INT DEFAULT 0,
    monthly_order_value DECIMAL(15,2) DEFAULT 0,
    last_calculated_month VARCHAR(7),
    last_updated TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id)
);
```

---

## 7. Implementation Phases

### Phase 1: Bootstrap (Day 1)
- [ ] Initialize Java project with Maven
  - Minimal POM: `maven-compiler-plugin` (source/target 17)
  - Dependencies: jackson-databind (for JSON), h2 (for embedded DB), junit-jupiter (for tests)
- [ ] Setup project structure: handler, service, repository, model, util
- [ ] Create `Server` class: bootstraps `HttpServer`, registers routes/handlers
- [ ] Setup H2 database: JDBC connection, schema creation via SQL script
- [ ] Create base enums (`BillingCycle`, `MembershipStatus`, `BenefitType`)

### Phase 2: Core Models & Data Access (Day 1-2)
- [ ] Implement POJOs: `User`, `MembershipPlan`, `MembershipTier`, `Membership`, `BenefitConfig`, `OrderStats`
- [ ] Create `Repository` classes using plain JDBC + H2
  - `JdbcUserRepository`, `JdbcPlanRepository`, `JdbcTierRepository`, `JdbcMembershipRepository`, `JdbcOrderStatsRepository`
- [ ] Repository pattern with interfaces for testability
- [ ] Create `DatabaseInitializer` to run `schema.sql` and `data.sql` on startup
- [ ] Seed data in `data.sql`
  - 3 Plans (Monthly $9.99, Quarterly $24.99, Yearly $79.99)
  - 3 Tiers (Silver, Gold, Platinum) with criteria JSON
  - Sample benefit configs
  - Demo users with order stats

### Phase 3: Business Services (Day 2-3)
- [ ] `MembershipService`: subscribe, cancel, renew
- [ ] `TierEvaluationService`: evaluate eligibility, upgrade/downgrade logic
- [ ] `BenefitResolverService`: resolve active benefits for a user
- [ ] `OrderStatsService`: update stats, trigger tier re-evaluation
- [ ] `MembershipLifecycleService`: handle status transitions with validation
- [ ] Manual wiring in `AppConfig` / `DependencyFactory` (no Spring IoC)

### Phase 4: HTTP API Layer (Day 3)
- [ ] Create `ApiServer` class using `com.sun.net.httpserver.HttpServer`
- [ ] Build `BaseHandler` abstract class with common request/response helpers
  - Parse JSON body → POJO (Jackson)
  - Serialize POJO → JSON response
  - Handle query params, path variables
  - Standard error responses (400, 404, 409, 500)
- [ ] Implement handlers (one per route):
  - `PlanHandler` (GET /plans, GET /plans/{id})
  - `TierHandler` (GET /tiers)
  - `MembershipHandler` (POST /memberships, GET /memberships/{userId}, PUT /memberships/{id}/upgrade, PUT /memberships/{id}/downgrade, PUT /memberships/{id}/cancel, PUT /memberships/{id}/renew, GET /memberships/{userId}/benefits)
  - `UserHandler` (GET /users/{id}/stats, POST /users/{id}/orders)
- [ ] Router/Context mapping in `ApiServer`

### Phase 5: Business Rules & Validation (Day 3-4)
- [ ] Prevent duplicate active memberships
- [ ] Tier upgrade validation (can only go up)
- [ ] Downgrade validation (can only go down)
- [ ] Cancellation: mark cancelled, keep till endDate
- [ ] Auto-renewal logic (scheduled background thread with `ScheduledExecutorService`)
- [ ] Concurrent update protection using synchronized blocks or optimistic DB versioning

### Phase 6: Testing (Day 4-5)
- [ ] Unit tests for services (pure Java, mock repositories manually)
- [ ] Integration tests for HTTP handlers (spin up `HttpServer` on random port, send HTTP requests)
- [ ] Concurrent update tests (simulate race conditions with multiple threads)
- [ ] Demo script / curl commands

### Phase 7: Polish & Demo (Day 5)
- [ ] Add Swagger/OpenAPI docs (`springdoc-openapi`)
- [ ] Health check endpoint (`/actuator/health`)
- [ ] H2 Console access for inspection
- [ ] README with setup instructions
- [ ] Demo walkthrough document

---

## 8. Directory Structure

```
firstclub-membership/
├── src/
│   ├── main/
│   │   ├── java/com/firstclub/membership/
│   │   │   ├── Main.java                      # Entry point, starts HTTP server
│   │   │   ├── AppConfig.java                 # Manual dependency wiring
│   │   │   ├── server/
│   │   │   │   ├── ApiServer.java             # HttpServer bootstrap + routing
│   │   │   │   └── BaseHandler.java           # Abstract handler with JSON helpers
│   │   │   ├── handler/
│   │   │   │   ├── PlanHandler.java
│   │   │   │   ├── TierHandler.java
│   │   │   │   ├── MembershipHandler.java
│   │   │   │   └── UserHandler.java
│   │   │   ├── model/
│   │   │   │   ├── User.java
│   │   │   │   ├── MembershipPlan.java
│   │   │   │   ├── MembershipTier.java
│   │   │   │   ├── Membership.java
│   │   │   │   ├── BenefitConfig.java
│   │   │   │   ├── OrderStats.java
│   │   │   │   ├── BillingCycle.java          # enum
│   │   │   │   ├── MembershipStatus.java      # enum
│   │   │   │   └── BenefitType.java           # enum
│   │   │   ├── dto/
│   │   │   │   ├── SubscribeRequest.java
│   │   │   │   ├── UpgradeRequest.java
│   │   │   │   ├── MembershipResponse.java
│   │   │   │   ├── PlanResponse.java
│   │   │   │   └── BenefitResponse.java
│   │   │   ├── service/
│   │   │   │   ├── MembershipService.java
│   │   │   │   ├── TierEvaluationService.java
│   │   │   │   ├── BenefitResolverService.java
│   │   │   │   ├── OrderStatsService.java
│   │   │   │   └── MembershipLifecycleService.java
│   │   │   ├── repository/
│   │   │   │   ├── UserRepository.java          # interface
│   │   │   │   ├── JdbcUserRepository.java      # impl
│   │   │   │   ├── PlanRepository.java          # interface
│   │   │   │   ├── JdbcPlanRepository.java      # impl
│   │   │   │   ├── TierRepository.java          # interface
│   │   │   │   ├── JdbcTierRepository.java      # impl
│   │   │   │   ├── MembershipRepository.java    # interface
│   │   │   │   ├── JdbcMembershipRepository.java # impl
│   │   │   │   └── OrderStatsRepository.java    # interface + impl
│   │   │   ├── db/
│   │   │   │   ├── DatabaseConfig.java         # H2 connection setup
│   │   │   │   └── DatabaseInitializer.java    # schema + seed data
│   │   │   ├── exception/
│   │   │   │   ├── MembershipException.java
│   │   │   │   └── ErrorResponse.java
│   │   │   └── util/
│   │   │       ├── JsonUtil.java               # Jackson wrapper
│   │   │       └── DateUtil.java
│   │   └── resources/
│   │       ├── schema.sql
│   │       └── data.sql
│   └── test/
│       └── java/com/firstclub/membership/
│           ├── service/
│           └── handler/
├── pom.xml
├── mvnw
└── README.md
```

---

## 9. Key Design Decisions

### 9.1 Extensibility
- **Strategy Pattern**: `BenefitCalculator` interface for different benefit types
- **Plugin Architecture**: New benefit types added without changing core code
- **Configurable Criteria**: Tier criteria stored as JSON — easy to adjust thresholds

### 9.2 Concurrency
- Optimistic locking (`@Version`) on Membership prevents lost updates
- Database-level constraints (UNIQUE on user_id for active memberships)
- Event-driven tier re-evaluation decouples order processing from membership updates

### 9.3 Configurability
- Benefits defined in `benefit_configs` table, not hardcoded
- Tier criteria stored as JSON blobs — no schema changes needed
- Feature flags via `active` columns on plans/tiers

---

## 10. Demo Scenario

```
1. User "Alice" views plans → sees Monthly ($9.99), Quarterly ($24.99), Yearly ($79.99)
2. Alice subscribes to Monthly + Silver tier
3. Alice places 6 orders totaling $1200 this month
4. System auto-evaluates: qualifies for GOLD
5. Membership upgraded to GOLD → extra 15% discount unlocked
6. Alice views benefits: Free Delivery, 15% Discount, Exclusive Deals
7. Alice downgrades back to Silver (allowed)
8. Alice cancels → status CANCELLED, valid till endDate
```

---

## 11. Success Criteria

- [x] All APIs functional and testable via curl/HTTP client
- [x] Subscription lifecycle works: create → upgrade → downgrade → cancel
- [x] Tier evaluation triggers correctly based on order stats
- [x] Benefits are dynamically resolved from configuration
- [x] Concurrent updates handled safely (DB versioning / synchronized)
- [x] Demo data seeded on startup
- [x] Tests cover core business logic
- [x] Code is modular and extensible (interfaces + plain Java)

---

## 12. Estimated Effort

| Phase | Duration |
|-------|----------|
| Bootstrap & Entities | 4-6 hours |
| Business Services | 6-8 hours |
| REST APIs | 4-6 hours |
| Validation & Edge Cases | 4-6 hours |
| Testing & Demo | 4-6 hours |
| **Total** | **~24-32 hours** |
