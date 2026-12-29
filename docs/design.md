# How Foodio handles an order

## Architecture

```mermaid
flowchart LR
    React[React + TypeScript] -->|REST + bearer token| Security[Spring Security]
    subgraph Spring Boot
    Security --> Identity
    Security --> Catalogue
    Security --> Checkout
    Security --> Operations
    Checkout --> Workflow
    Workflow <--> Gateway[Signed payment simulator]
    end
    Catalogue --> Redis[(Redis)]
    Security --> Redis
    Identity --> DB[(PostgreSQL)]
    Catalogue --> DB
    Workflow --> DB
    Operations --> DB
    Checkout --> DB
```

The app has one transactional database. A buyer row lock serializes cart changes and placement. A restaurant lock protects checkout against concurrent menu edits. A coupon row lock serializes redemption checks. A unique buyer and request key prevents duplicate orders. Item prices, names, restaurant name and destination are copied at placement. The API rejects a stale expected total before charging.

## Data model

```mermaid
erDiagram
    ACCOUNT ||--o{ ADDRESS : saves
    ACCOUNT ||--o{ RESTAURANT : owns
    RESTAURANT ||--o{ CATEGORY : groups
    CATEGORY ||--o{ DISH : includes
    ACCOUNT ||--o{ CART_LINE : selects
    DISH ||--o{ CART_LINE : appears_in
    ACCOUNT ||--o{ PURCHASE : places
    ACCOUNT o|--o{ PURCHASE : delivers
    RESTAURANT ||--o{ PURCHASE : fulfills
    COUPON o|--o{ PURCHASE : discounts
    PURCHASE ||--|{ ORDER_LINE : snapshots
    DISH ||--o{ ORDER_LINE : source
    PURCHASE ||--|| PAYMENT : settles
    PURCHASE ||--|{ HISTORY : records
    PURCHASE ||--o| REVIEW : qualifies
    RESTAURANT ||--o{ REVIEW : receives
    ACCOUNT ||--o{ AUDIT : acts
```

## Order state machine

```mermaid
stateDiagram-v2
    [*] --> CREATED
    CREATED --> PAYMENT_PENDING
    PAYMENT_PENDING --> PAYMENT_FAILED
    PAYMENT_PENDING --> PLACED
    PLACED --> CANCELLED: buyer cancels or kitchen rejects
    PLACED --> RESTAURANT_ACCEPTED
    RESTAURANT_ACCEPTED --> PREPARING
    PREPARING --> READY_FOR_PICKUP
    READY_FOR_PICKUP --> ASSIGNED
    ASSIGNED --> READY_FOR_PICKUP: decline
    ASSIGNED --> ASSIGNED: reassign
    ASSIGNED --> DRIVER_ACCEPTED
    DRIVER_ACCEPTED --> ASSIGNED: reassign
    DRIVER_ACCEPTED --> PICKED_UP
    PICKED_UP --> DELIVERED
```

A cancelled order stays cancelled after a simulated refund. The payment moves from REFUND_PENDING to REFUNDED. Reviews require a delivered order owned by the caller. The order ID is the review primary key. Moderation and submission take the same restaurant lock and recompute the visible average and count before commit.

## Verification

The backend suite exercises identity, address privacy, checkout, coupon limits, replayed and forged callbacks, rejected transitions, delivery isolation, moderation and account revocation. The React suite checks session restoration, access guards, forms, address saving, checkout keys and reviews. GitHub Actions provisions PostgreSQL and Redis. The default Maven test uses H2 with a Redis fallback.

A four-role Chromium run on a fresh local database produced the [walkthrough](walkthrough.mp4). The video uses captioned screen captures of the actual flow. The seeded roles created a restaurant and menu, approved it, placed and delivered an order, submitted a review and tested moderation.

On the development machine, four concurrent clients made 40 successful search requests and 40 successful warm menu requests for one published restaurant. Observed p95 was 152 ms and 169 ms respectively. Reproduce with `node docs/smoke.mjs` while the local API is running. These measurements describe a small local fixture. In a separate checkout check, eight simultaneous submissions with the same key created one order. Four identical failed payment events produced one failure transition.

Order polling previously performed one query plus two per order. The queue now loads a page of at most 20 orders, its lines and its history in three queries, excluding authentication. The admin summary shows request metrics since process startup and mean time between adjacent history events over the latest 500 entries.
