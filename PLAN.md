# Zomato-Style Food Delivery Platform
## Five-Phase Engineering Build Plan
**Stack:** Java 21, Spring Boot 3, React + TypeScript, PostgreSQL, Redis, Docker  
**Architecture:** Modular monolith first; split services only when there is a measured reason  
**Deployment:** Not included in the current five-phase scope; revisit after the application is complete and tested locally  
**Scope:** A portfolio-grade food ordering platform inspired by Zomato—not a pixel-perfect copy and not a production clone of Zomato's proprietary systems.

---

# 0. Product definition and engineering rules

## 0.1 Product outcome

Build a web application where:

- Customers can discover restaurants, search and filter them, inspect menus, manage a cart, place orders, pay through a payment gateway sandbox, and track order status.
- Restaurant owners can manage their restaurant profile, menu, availability, incoming orders, and preparation status.
- Delivery partners can view assigned deliveries and update delivery progress.
- Administrators can manage users, restaurants, categories, promotions, and operational issues.

The application should demonstrate backend engineering depth: transactional order placement, role-based authorization, caching, concurrency handling, payment idempotency, state transitions, auditability, and observability.

## 0.2 Explicit scope boundaries

Build a convincing end-to-end product, but do not attempt to reproduce every Zomato feature.

**In scope**
- Customer, restaurant-owner, delivery-partner, and admin roles
- Restaurant discovery, cuisines, ratings, price range, open/closed state
- Menu categories and menu items
- Cart and checkout
- Address management
- Coupon validation
- Order lifecycle and status history
- Payment sandbox integration with a mock fallback
- Restaurant order management
- Delivery assignment and tracking updates
- Reviews and ratings after completed orders
- Admin dashboard and basic operational controls
- Redis caching, rate limiting, and short-lived state where appropriate

**Out of scope for the first release**
- Real driver GPS tracking and background mobile location collection
- Native Android/iOS applications
- Real cash settlement and restaurant payouts
- AI recommendations, social feeds, table reservations, subscriptions
- Multi-country tax and currency support
- Microservices, Kafka, Kubernetes, and distributed event infrastructure

Do not add infrastructure merely to make the architecture diagram look impressive. A well-designed modular monolith is a stronger portfolio project than several incomplete microservices.

## 0.3 Technology choices

| Layer | Choice | Reason |
|---|---|---|
| Backend | Java 21 + Spring Boot 3 | Mature ecosystem, strong typing, production patterns |
| API | REST + JSON | Straightforward React integration and easy testing |
| Frontend | React + TypeScript + Vite | Component-driven UI and type safety |
| UI | Tailwind CSS or Material UI | Consistent, responsive interface |
| Database | PostgreSQL | Relational transactions and constraints |
| Cache | Redis | Restaurant/menu caching, rate limits, temporary checkout data |
| Persistence | Spring Data JPA / Hibernate | Productive relational mapping |
| Security | Spring Security + JWT | Authentication and role-based authorization |
| Validation | Jakarta Bean Validation | Request validation |
| API docs | Springdoc OpenAPI | Interactive API contract |
| Tests | JUnit 5, Mockito, Testcontainers; Vitest/React Testing Library | Unit, integration, and UI testing |
| Local environment | Docker Compose | Reproducible dependencies |
| CI | GitHub Actions | Build and test on every pull request |
| Local environment | Docker Compose | Reproducible local development environment |

Use Maven unless there is a strong reason to choose Gradle. Use a payment provider's test environment only after the order and payment state model is stable.

## 0.4 Architecture

Start with a **modular monolith**. Each module owns its domain logic and exposes a small internal interface. Modules may share one PostgreSQL database in the first release, but should not reach into each other's repositories casually.

```text
React Web App
    |
    | HTTPS / REST / JSON
    v
Spring Boot Application
    |
    +-- identity       Authentication, users, roles, addresses
    +-- restaurant     Restaurant profiles, hours, serviceability
    +-- catalogue      Cuisine, menu categories, menu items
    +-- discovery      Search, filters, sorting, nearby discovery
    +-- cart           Cart, cart validation, price calculation
    +-- ordering       Orders, order items, state transitions
    +-- payment        Payment intents, callbacks, refunds (sandbox)
    +-- delivery       Delivery assignments and status updates
    +-- promotion      Coupons and discount rules
    +-- review         Ratings and reviews
    +-- administration Admin actions and audit records
    |
    +-- PostgreSQL
    +-- Redis
    +-- External payment/maps services (optional integrations)
```

Suggested backend package structure:

```text
com.example.fooddelivery
  common/
    config/
    exception/
    response/
    security/
    observability/
  identity/
    controller/
    service/
    repository/
    domain/
    dto/
  restaurant/
  catalogue/
  discovery/
  cart/
  ordering/
  payment/
  delivery/
  promotion/
  review/
  administration/
```

Keep controllers thin. Put business rules in services/domain logic. Use DTOs at API boundaries; do not serialize JPA entities directly.

## 0.5 Core domain model

The following is a starting model, not a mandate to create every table on day one.

| Entity | Important fields / relationships |
|---|---|
| User | id, name, email, phone, password_hash, role, enabled |
| Address | id, user_id, label, address fields, latitude, longitude, is_default |
| Restaurant | id, owner_id, name, description, address, latitude, longitude, status, average_rating |
| RestaurantHours | restaurant_id, day_of_week, opening_time, closing_time |
| Cuisine | id, name |
| RestaurantCuisine | restaurant_id, cuisine_id |
| MenuCategory | id, restaurant_id, name, display_order, active |
| MenuItem | id, category_id, name, description, price, image_url, available, veg_flag |
| Cart | id, user_id, restaurant_id, updated_at |
| CartItem | id, cart_id, menu_item_id, quantity, selected_notes |
| CustomerOrder | id, customer_id, restaurant_id, address_snapshot, status, subtotal, discount, delivery_fee, tax, total |
| OrderItem | id, order_id, menu_item_id, item_name_snapshot, unit_price_snapshot, quantity |
| OrderStatusHistory | id, order_id, old_status, new_status, changed_by, created_at |
| Payment | id, order_id, provider_reference, amount, status, idempotency_key |
| Coupon | id, code, discount_type, discount_value, min_order_value, max_discount, starts_at, expires_at, usage_limit |
| CouponRedemption | id, coupon_id, user_id, order_id |
| DeliveryAssignment | id, order_id, partner_id, status, assigned_at, delivered_at |
| Review | id, order_id, customer_id, restaurant_id, rating, comment |
| AuditLog | id, actor_id, action, entity_type, entity_id, created_at |

Important design rules:
1. Store money as `BigDecimal`, never `float` or `double`.
2. Store timestamps as UTC instants; convert for display using the user's/restaurant's timezone.
3. Store an order's address and item names/prices as snapshots. Later profile/menu edits must not rewrite old orders.
4. Add database constraints and indexes for invariants, not just Java validation.
5. Use enums for controlled states, but design API serialization deliberately.
6. Do not trust prices, discounts, totals, role names, or ownership IDs supplied by the browser. Recalculate and authorize on the server.

## 0.6 Order lifecycle

Define the state machine before implementing checkout.

```text
CREATED
  -> PAYMENT_PENDING
  -> PLACED
  -> RESTAURANT_ACCEPTED
  -> PREPARING
  -> READY_FOR_PICKUP
  -> PICKED_UP
  -> DELIVERED

Alternative terminal paths:
PAYMENT_PENDING -> PAYMENT_FAILED
PLACED / RESTAURANT_ACCEPTED -> CANCELLED (subject to policy)
```

Rules:
- Only the customer who owns an order can view it.
- Restaurant owners can act only on orders for their restaurant.
- Delivery partners can update only deliveries assigned to them.
- Admin actions require an admin role and should be audited.
- A delivered or cancelled order cannot move backwards.
- Every successful transition creates an `OrderStatusHistory` record.
- Payment success must be verified server-to-server or through a verified provider callback. Never trust a frontend success redirect.

---

# 1. Phase One — Foundation, identity, and application shell

**Objective:** Establish a runnable full-stack project with secure identity, role-aware navigation, local infrastructure, API conventions, and CI.

**Expected duration:** 1–2 weeks, depending on experience.

## 1.1 Backend tasks

1. Create a Spring Boot 3 / Java 21 Maven project.
2. Add dependencies:
   - Spring Web
   - Spring Data JPA
   - Spring Security
   - Validation
   - PostgreSQL driver
   - Flyway
   - Spring Data Redis
   - Spring Boot Actuator
   - Springdoc OpenAPI
   - Lombok only if the team uses it consistently
   - Testcontainers, JUnit, Mockito
3. Configure profiles:
   - `local`
   - `test`
   - `prod`
4. Configure PostgreSQL and Redis through environment variables.
5. Add Flyway migration setup. Do not rely on Hibernate `ddl-auto=update` in shared or production environments.
6. Create a consistent API response/error convention.
7. Add global exception handling with meaningful HTTP status codes.
8. Add request validation and pagination conventions.
9. Implement user registration, login, logout/token invalidation strategy, and current-user endpoint.
10. Implement password hashing with BCrypt or Argon2.
11. Implement JWT access tokens. If refresh tokens are used, store/rotate them securely and revoke them on logout.
12. Implement role-based authorization:
    - `CUSTOMER`
    - `RESTAURANT_OWNER`
    - `DELIVERY_PARTNER`
    - `ADMIN`
13. Add ownership checks. A role check alone is not sufficient; an owner must not manage another owner's restaurant.
14. Seed a local admin account and test data through a development-only seed process. Never hardcode production credentials.

## 1.2 Frontend tasks

1. Create React + TypeScript + Vite project.
2. Configure routing and route guards.
3. Build shared layout:
   - Header/navigation
   - Footer
   - Loading state
   - Error state
   - Toast notifications
   - Responsive page container
4. Build pages:
   - Landing page
   - Register
   - Login
   - Customer profile
   - Not found / unauthorized
5. Add a typed API client. Centralize base URL, token handling, and error parsing.
6. Keep authentication state in a predictable place (Context or a small state library).
7. Do not put secrets in Vite environment variables; frontend environment values are public.
8. Build role-aware navigation without treating frontend route guards as security.

## 1.3 Suggested API contract

| Method | Endpoint | Access | Purpose |
|---|---|---|---|
| POST | `/api/v1/auth/register` | Public | Register customer |
| POST | `/api/v1/auth/login` | Public | Authenticate |
| POST | `/api/v1/auth/refresh` | Refresh-token policy | Rotate access token, if implemented |
| POST | `/api/v1/auth/logout` | Authenticated | Revoke refresh/session token, if implemented |
| GET | `/api/v1/users/me` | Authenticated | Current profile |
| PATCH | `/api/v1/users/me` | Authenticated | Update profile |
| GET | `/api/v1/users/me/addresses` | Customer | List addresses |
| POST | `/api/v1/users/me/addresses` | Customer | Add address |
| PATCH | `/api/v1/users/me/addresses/{id}` | Owner | Update address |
| DELETE | `/api/v1/users/me/addresses/{id}` | Owner | Delete address |
| GET | `/actuator/health` | Restricted/public health policy | Health check |

Use DTOs such as `RegisterRequest`, `LoginRequest`, `AuthResponse`, `UserProfileResponse`, and `AddressRequest`.

## 1.4 Frontend acceptance criteria

- A customer can register, log in, refresh the page, and remain authenticated according to the token strategy.
- Invalid credentials produce a clear error without exposing sensitive details.
- A customer cannot open owner/admin pages by typing a URL.
- API calls return correct 401/403 responses when unauthenticated or unauthorized.
- A user cannot read or modify another user's address by changing an ID.
- Layout works on mobile and desktop.

## 1.5 Tests and evidence

- Unit tests for registration validation and password handling.
- Integration tests for auth endpoints and authorization.
- Tests for address ownership.
- Frontend tests for login validation, loading, error, and authenticated states.
- OpenAPI documentation generated and accessible locally.
- GitHub Actions builds backend and frontend on pull requests.

**Phase exit gate:** Fresh clone + documented environment setup must start the app locally. Registration/login, authorization, migrations, tests, and CI must work before Phase Two begins.

---

# 2. Phase Two — Restaurant onboarding, catalogue, and discovery

**Objective:** Make the platform useful before checkout: owners can publish restaurants and menus; customers can discover restaurants and browse items.

**Expected duration:** 2 weeks.

## 2.1 Restaurant onboarding and management

Backend:
1. Create restaurant profile CRUD for restaurant owners.
2. Model restaurant status: `DRAFT`, `PENDING_APPROVAL`, `ACTIVE`, `REJECTED`, `SUSPENDED`.
3. Require admin approval before public listing.
4. Add restaurant operating hours and temporary availability.
5. Add cuisine association.
6. Add image URL support first; integrate object storage later if needed.
7. Enforce owner-to-restaurant ownership on every management endpoint.
8. Add admin approval/rejection endpoints and audit records.

Frontend:
1. Owner dashboard shell.
2. Restaurant creation/edit form.
3. Operating-hours editor.
4. Cuisine selector.
5. Restaurant status and approval feedback.
6. Admin restaurant approval queue.

## 2.2 Menu management

Backend:
1. Create menu categories per restaurant.
2. Create/update/archive menu items.
3. Support item availability, vegetarian flag, description, image, and price.
4. Validate that category and item belong to the same restaurant.
5. Prevent customers from ordering inactive/unavailable items.
6. Add pagination/sorting for large menus.

Frontend:
1. Restaurant menu management screen.
2. Category management.
3. Item create/edit form.
4. Availability toggle.
5. Customer restaurant detail page with menu sections.
6. Search within a restaurant's menu.

## 2.3 Discovery and search

Start with PostgreSQL queries. Do not introduce Elasticsearch just to implement a basic search box.

Support:
- Search by restaurant name
- Search by cuisine
- Search by menu item
- Filter by vegetarian options
- Filter by minimum rating
- Filter by price band
- Filter by open now
- Sort by rating, estimated delivery time (if you have a defensible estimate), or price

For a first version, location can be a selected delivery area or postal code. Add proper distance-based search only when you have reliable coordinates and serviceability rules.

Example endpoint:

`GET /api/v1/restaurants?query=pizza&cuisine=Italian&minRating=4&vegOnly=true&sort=rating&page=0&size=12`

Return a paginated response with:
- Restaurant ID and name
- Thumbnail
- Cuisine labels
- Rating and review count
- Price range
- Open/closed state
- Approximate delivery estimate only if calculated from a defined rule

## 2.4 Redis caching

Add caching only after measuring the uncached endpoint.

Good initial cache candidates:
- Public restaurant detail
- Public menu for an active restaurant
- Cuisine/category list

Rules:
- Define TTLs.
- Invalidate/update relevant keys after owner changes menu/profile data.
- Do not cache user-specific or permission-sensitive responses under a shared key.
- Do not cache cart totals or final checkout decisions as authoritative values.
- Include cache-miss and cache-hit tests where practical.

## 2.5 Suggested APIs

| Method | Endpoint | Access |
|---|---|---|
| POST | `/api/v1/owner/restaurants` | Restaurant owner |
| PATCH | `/api/v1/owner/restaurants/{id}` | Owning restaurant owner |
| GET | `/api/v1/restaurants` | Public |
| GET | `/api/v1/restaurants/{id}` | Public |
| POST | `/api/v1/admin/restaurants/{id}/approve` | Admin |
| POST | `/api/v1/admin/restaurants/{id}/reject` | Admin |
| POST | `/api/v1/owner/restaurants/{id}/categories` | Owner |
| POST | `/api/v1/owner/categories/{id}/items` | Owner |
| PATCH | `/api/v1/owner/items/{id}` | Owner |
| GET | `/api/v1/restaurants/{id}/menu` | Public |

## 2.6 Phase exit gate

- An owner can create a restaurant, submit it, and manage its menu after approval.
- Admin can approve/reject restaurants.
- Customers can search, filter, open restaurant details, and view menus.
- Cross-owner access is blocked and tested.
- Cache invalidation is correct when menu data changes.
- Search and listing endpoints are paginated and indexed.

---

# 3. Phase Three — Cart, pricing, coupons, checkout, and orders

**Objective:** Implement the central transaction: a customer can build a cart and create a valid order without price tampering, duplicate submission, or inconsistent state.

**Expected duration:** 2–3 weeks. This is the most important backend phase.

## 3.1 Cart design

Rules:
- A cart belongs to one customer.
- A cart contains items from one restaurant only. Adding an item from another restaurant should prompt the customer to clear/switch the cart.
- Quantity must be positive and bounded.
- Server fetches current item prices; browser-provided prices are ignored.
- Unavailable items are rejected or removed with an explicit message.
- Cart is mutable; an order is an immutable purchase snapshot.

Implement:
- Get cart
- Add item
- Update quantity
- Remove item
- Clear cart
- Validate cart before checkout

Possible endpoints:

| Method | Endpoint |
|---|---|
| GET | `/api/v1/cart` |
| POST | `/api/v1/cart/items` |
| PATCH | `/api/v1/cart/items/{cartItemId}` |
| DELETE | `/api/v1/cart/items/{cartItemId}` |
| DELETE | `/api/v1/cart` |

## 3.2 Pricing engine

Create one backend pricing service used by cart preview and checkout.

Calculate:
- Item subtotal
- Coupon discount
- Delivery fee
- Platform/service fee (optional; disclose it in UI)
- Taxes (only if you implement a correct, configurable rule)
- Final total

Use `BigDecimal` with a defined currency scale and rounding mode. Keep the calculation breakdown in the response.

Do not invent tax rules. For a portfolio demo, label the tax calculation as a configurable demo rule and make the assumptions visible.

## 3.3 Coupon engine

Support:
- Fixed amount or percentage discount
- Minimum order value
- Maximum discount
- Start/end dates
- Global usage limit
- Per-user usage limit
- Active/inactive state

Validate coupon eligibility on the server during checkout. Prevent race conditions around usage limits using a transaction and an appropriate database constraint/locking strategy. A coupon preview is not a reservation.

## 3.4 Order placement transaction

Recommended flow:

1. Client submits selected address and optional coupon code.
2. Backend authenticates customer.
3. Backend loads cart from trusted storage.
4. Backend checks restaurant is active and accepting orders.
5. Backend revalidates each item and current price.
6. Backend validates address/serviceability.
7. Backend recalculates all totals.
8. Backend creates order and order-item snapshots.
9. Backend creates a payment record in `PENDING` state if online payment is selected.
10. Backend reserves/redeems coupon according to the chosen policy.
11. Backend commits the transaction.
12. Backend returns order ID and payment initiation details.

For cash-on-delivery/demo cash payment, define a separate path and do not pretend it is an online payment.

## 3.5 Idempotency and concurrency

This is a key portfolio differentiator.

- Require an `Idempotency-Key` for order creation.
- Persist the key with customer identity and request/result reference.
- Repeated requests with the same key must return the original outcome, not create duplicate orders.
- Add database uniqueness constraints for idempotency scope.
- Use transactions around order creation and coupon redemption.
- Consider optimistic locking (`@Version`) for cart updates.
- Handle the case where a menu item becomes unavailable between cart display and checkout.
- Avoid relying on a frontend disabled button as duplicate-order protection.

## 3.6 Order APIs

| Method | Endpoint | Access |
|---|---|---|
| POST | `/api/v1/orders` | Customer |
| GET | `/api/v1/orders` | Customer, own orders |
| GET | `/api/v1/orders/{id}` | Authorized participants |
| POST | `/api/v1/orders/{id}/cancel` | Customer, policy permitting |
| GET | `/api/v1/orders/{id}/history` | Authorized participants |
| GET | `/api/v1/owner/orders` | Restaurant owner |
| POST | `/api/v1/owner/orders/{id}/accept` | Owning restaurant |
| POST | `/api/v1/owner/orders/{id}/reject` | Owning restaurant |
| POST | `/api/v1/owner/orders/{id}/preparing` | Owning restaurant |
| POST | `/api/v1/owner/orders/{id}/ready` | Owning restaurant |

Prefer explicit action endpoints or a command endpoint with validated transitions over a generic endpoint that lets clients set arbitrary order status.

## 3.7 Frontend tasks

Customer:
- Cart drawer/page
- Quantity controls
- Restaurant-switch confirmation
- Coupon entry and feedback
- Address selection
- Checkout price breakdown
- Order confirmation
- Order history and detail page

Owner:
- Incoming order queue
- Order detail with item snapshot
- Accept/reject controls with reason
- Preparation/ready controls

## 3.8 Phase exit gate

- Customer can place an order end to end using a demo payment path.
- Server always recalculates prices.
- Old orders preserve item/address snapshots.
- Duplicate order submission is idempotent.
- Coupon limits cannot be trivially exceeded through concurrent requests.
- Invalid state transitions are rejected and recorded.
- Integration tests cover rollback and failure cases.

---

# 4. Phase Four — Payments, restaurant operations, delivery, and live order experience

**Objective:** Turn the order record into an operational workflow from restaurant acceptance to delivery.

**Expected duration:** 2–3 weeks.

## 4.1 Payment integration

Start with a payment-provider sandbox or a deterministic mock provider. Choose one provider based on account availability and supported geography.

Implement:
1. Create payment intent/order with provider.
2. Store provider reference and expected amount.
3. Verify provider callback/webhook signature on the backend.
4. Process success/failure events idempotently.
5. Verify amount, currency, order reference, and payment status.
6. Store raw callback metadata carefully, excluding secrets and sensitive payment data.
7. Add payment reconciliation status for cases where the browser closes before redirect.
8. Implement refunds only if the provider sandbox supports them; otherwise provide a clearly labelled simulated admin refund.

Never store card numbers, CVVs, or raw payment credentials.

Payment state model:
- `CREATED`
- `PENDING`
- `SUCCEEDED`
- `FAILED`
- `REFUND_PENDING`
- `REFUNDED`

Order state and payment state are separate. A payment failure should not accidentally create a restaurant-visible paid order.

## 4.2 Restaurant operations

Build an owner dashboard with:
- New orders
- Accepted/preparing orders
- Ready for pickup
- Completed/rejected/cancelled history
- Restaurant open/closed toggle
- Menu availability controls
- Basic daily order and revenue summaries

Enforce transitions on the server. A restaurant cannot mark an order delivered; that belongs to delivery workflow.

## 4.3 Delivery partner workflow

Build a simple delivery workflow, not a fake GPS system.

1. Admin or system assigns an available delivery partner.
2. Partner sees assigned orders.
3. Partner accepts or rejects an assignment according to a defined rule.
4. Partner updates:
   - `ARRIVED_AT_RESTAURANT` (optional)
   - `PICKED_UP`
   - `DELIVERED`
5. Customer sees the latest status and status history.

For a first version, use manual/admin assignment. Automatic dispatch optimization is a separate problem and should not block a working product.

## 4.4 Live updates

Choose one:
- **Polling first:** customer polls order status every 5–10 seconds while the order is active. Simpler and reliable for a portfolio demo.
- **WebSocket/SSE later:** push status changes when the basic lifecycle is correct.

Do not add WebSockets before the state machine and authorization are tested.

If using WebSockets:
- Authenticate the connection.
- Authorize subscriptions per order.
- Do not let a customer subscribe to arbitrary order IDs.
- Treat messages as notifications, not the source of truth. The REST API remains authoritative.

## 4.5 Maps and serviceability

Optional integration:
- Save customer and restaurant coordinates.
- Use a maps/geocoding provider for address selection or route display.
- Validate whether a restaurant serves the selected address using a simple radius or delivery-zone rule.
- Show approximate distance only if calculated from real coordinates.

Do not claim real-time driver tracking unless the app actually receives and processes location updates from a delivery client.

## 4.6 Phase exit gate

- Online sandbox payment success/failure is verified server-side.
- Duplicate webhooks do not duplicate payment/order transitions.
- Restaurant can accept and progress orders.
- Delivery partner can update only assigned deliveries.
- Customer sees a reliable order timeline.
- Status transitions and all privileged actions are audited.

---

# 5. Phase Five — Admin, quality, performance, security, and portfolio polish

**Objective:** Make the application reliable, secure, well-tested, and easy for a reviewer to evaluate. Production deployment is intentionally postponed.

**Expected duration:** 2 weeks.

## 5.1 Admin capabilities

Build:
- User lookup and account disable/enable
- Restaurant approval, suspension, and reactivation
- Cuisine/category management
- Coupon creation and deactivation
- Order lookup and issue investigation
- Delivery assignment override
- Review moderation
- Audit log viewer

Every admin action should record actor, action, target, timestamp, and reason where applicable. Avoid a generic admin endpoint that can mutate arbitrary database fields.

## 5.2 Reviews and ratings

- Only customers with delivered orders can review the restaurant.
- One review per eligible order.
- Validate rating range (for example 1–5).
- Recalculate aggregate rating safely.
- Allow admin moderation.
- Do not accept a restaurant ID alone as proof that the customer visited it; verify the completed order relationship.

## 5.3 Security checklist

- Passwords hashed with a modern password encoder.
- JWT signing key comes from a secret manager/environment variable, never source control.
- CORS allows only known frontend origins in production.
- Validate and normalize all input.
- Enforce object-level authorization on every resource.
- Rate-limit login, registration, coupon validation, and sensitive endpoints.
- Prevent mass assignment by using request DTOs.
- Avoid leaking stack traces, SQL, tokens, and personal data in errors/logs.
- Use secure cookies if the chosen token design uses cookies; configure SameSite, Secure, and HttpOnly appropriately.
- Protect payment webhooks with signature verification and replay/idempotency controls.
- Keep dependencies updated and scan them.
- Add upload size/type checks if image uploads are introduced.

## 5.4 Performance and reliability

Measure before optimizing.

- Add database indexes for common filters and joins.
- Use pagination for all potentially large lists.
- Inspect slow queries and N+1 queries.
- Use Redis for appropriate public read caching and rate limiting.
- Set connection pool limits.
- Configure request timeouts for external providers.
- Use bounded retries only for transient operations and only when safe.
- Add idempotency for external side effects.
- Ensure cache failure does not make core ordering impossible.
- Add graceful error handling for payment-provider downtime.

## 5.5 Observability

- Structured logs with correlation/request IDs.
- Spring Boot Actuator health/readiness endpoints.
- Metrics for request count/latency/error rate.
- Business metrics: orders placed, payment failures, cancellation rate, order transition time.
- Do not log passwords, access tokens, payment secrets, or full sensitive addresses.
- Add an admin-friendly diagnostic view only for safe operational metadata.

## 5.6 Testing strategy

| Test type | What to test |
|---|---|
| Unit | Pricing, coupon eligibility, state transitions, role policies |
| Repository | Constraints, queries, pagination, locking |
| Integration | Auth, cart, checkout, payment callbacks, owner permissions |
| Contract/API | Request/response schemas and error codes |
| Frontend | Forms, cart behaviour, route states, order timeline |
| End-to-end | Register → discover → cart → checkout → payment → restaurant → delivery |
| Load smoke test | Restaurant listing, menu reads, checkout contention |
| Security | IDOR, privilege escalation, invalid JWT, rate limits, webhook forgery |

Use Testcontainers for PostgreSQL and Redis integration tests when feasible. H2 is not a complete substitute for PostgreSQL behaviour.

## 5.7 Local development and CI

Deployment is out of scope for this build. Keep the application easy to run locally and make sure automated checks are reliable.

1. Provide Docker Compose for local PostgreSQL and Redis.
2. Document the required Java, Node.js, and Docker versions.
3. Provide clear commands to run database migrations, backend tests, frontend tests, and both applications locally.
4. Add GitHub Actions to build and test the backend and frontend on pull requests.
5. Keep configuration environment-based, and provide a `.env.example` containing placeholders only.
6. Never commit database passwords, JWT signing keys, payment credentials, or other secrets.

## 5.8 Portfolio deliverables

The repository should include:
- Clear README with problem statement, features, architecture, setup, demo credentials policy, and screenshots
- Architecture diagram
- ER diagram
- Order state-machine diagram
- OpenAPI link or exported spec
- API collection (Postman/Bruno)
- Database migration scripts
- Docker Compose local setup
- Test report / CI badge
- Short demo video showing customer, owner, delivery, and admin flows
- Known limitations and future work

A strong resume bullet should state what you actually built and measured. Do not claim millions of users, production scale, or real-time GPS if you did not implement and test those capabilities.

**Phase exit gate:** A reviewer can clone the repository, follow the README, run the system, execute the main customer-to-delivery journey, inspect the architecture, and see automated tests passing.

---

# 6. Recommended API surface by role

This is a consolidated planning checklist. Keep the exact routes consistent in OpenAPI and frontend types.

| Domain | Example routes |
|---|---|
| Auth | `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` |
| Customer profile | `/users/me`, `/users/me/addresses` |
| Discovery | `/restaurants`, `/restaurants/{id}`, `/restaurants/{id}/menu` |
| Cart | `/cart`, `/cart/items` |
| Coupons | `/coupons/validate` |
| Orders | `/orders`, `/orders/{id}`, `/orders/{id}/history` |
| Owner | `/owner/restaurants`, `/owner/orders`, `/owner/items` |
| Payments | `/payments/{id}`, `/payments/webhooks/{provider}` |
| Delivery | `/delivery/assignments`, `/delivery/assignments/{id}/status` |
| Reviews | `/restaurants/{id}/reviews`, `/orders/{id}/review` |
| Admin | `/admin/restaurants`, `/admin/users`, `/admin/coupons`, `/admin/audit-logs` |

Use versioned routes (`/api/v1`) consistently in the actual implementation.

---

# 7. Multi-agent execution and handoff protocol

This project can be built with multiple AI coding agents, but parallelize by bounded module, not by asking several agents to modify the same core files.

## 7.1 Recommended agent roles

| Agent | Responsibility | Must not do |
|---|---|---|
| Architect / integrator | Own architecture, shared contracts, integration, code review | Rewrite modules without coordination |
| Backend identity agent | Auth, users, addresses, security tests | Change shared security conventions unilaterally |
| Backend catalogue agent | Restaurant, menu, discovery | Implement checkout/order logic |
| Backend transaction agent | Cart, pricing, coupon, orders, payment | Trust frontend totals |
| Frontend agent | React routes, components, API integration | Duplicate backend business rules |
| QA agent | Test plans, integration tests, regression checks | Change expected behaviour without approval |
| DevOps agent | Local Docker Compose, CI, development setup docs | Commit secrets or production credentials |

One person/agent must own integration. If all agents independently invent DTOs and endpoint names, the project will become expensive to merge.

## 7.2 Contract-first workflow

Before an agent starts a module, provide:
1. Its scope and exclusions.
2. Existing package/folder structure.
3. Database entities it owns.
4. API request/response contract.
5. Authorization rules.
6. Error cases.
7. Tests required.
8. Files it may modify.
9. Files it must not modify.

Commit an OpenAPI spec or shared API contract early. Frontend can use mocked responses while backend work proceeds.

## 7.3 Definition of done for every task

A task is not done merely because the code compiles.

- Implementation follows existing architecture and naming.
- Input validation exists.
- Authorization and ownership are enforced server-side.
- Error cases return consistent responses.
- Database changes use migrations.
- Unit/integration tests cover normal and failure paths.
- API docs and frontend types are updated.
- No secrets or debug code are committed.
- Build and relevant tests pass.
- Agent reports changed files, decisions, tests run, and unresolved issues.

## 7.4 Handoff note template

At the end of each agent session, require this exact structure:

```text
PROJECT: Food Delivery Platform
CURRENT PHASE:
COMPLETED:
- ...

CURRENT BRANCH / COMMIT:
- ...

FILES CREATED OR MODIFIED:
- path — purpose

API CONTRACT CHANGES:
- method + route — request/response changes

DATABASE CHANGES:
- migration name — tables/columns/indexes

TESTS RUN:
- command — result

KNOWN BUGS / LIMITATIONS:
- ...

DECISIONS MADE:
- ...

NEXT TASK:
- ...

DO NOT CHANGE:
- shared contracts or files that are owned by another agent
```

Store handoff notes in `docs/handoffs/phase-<n>-<module>.md` and update them after every meaningful merge.

## 7.5 Reusable agent prompt

```text
You are implementing one bounded module in a Java 21 + Spring Boot 3 and
React + TypeScript food-delivery application.

First inspect the existing repository. Do not assume files, APIs, entities,
or conventions exist. Do not replace the architecture.

Your assigned scope:
[PASTE TASK]

Constraints:
- Follow the existing package structure and code conventions.
- Use DTOs; never expose JPA entities directly.
- Use BigDecimal for money.
- Enforce authentication, role checks, and resource ownership on the backend.
- Use Flyway migrations for schema changes.
- Do not add Kafka or split the application into microservices.
- Do not invent or silently change API contracts.
- Do not modify files outside your ownership without explaining why.
- Add tests for success, validation failure, authorization failure, and relevant
  concurrency/idempotency cases.
- Run the relevant build and tests before finishing.

Before coding, report:
1. What you found in the repository.
2. Files you plan to modify.
3. API and database changes required.
4. Risks or contract conflicts.

After coding, report:
1. Files changed.
2. Behaviour implemented.
3. API/schema changes.
4. Tests run and results.
5. Known limitations.
6. Exact next task for the next agent.
```

---

# 8. Suggested repository layout

```text
food-delivery-platform/
  backend/
    pom.xml
    Dockerfile
    src/main/java/com/example/fooddelivery/
    src/main/resources/
      application.yml
      db/migration/
    src/test/
  frontend/
    package.json
    src/
      app/
      components/
      features/
        auth/
        discovery/
        restaurant/
        cart/
        checkout/
        orders/
        owner/
        delivery/
        admin/
      lib/
      types/
  infra/
    docker-compose.yml
  docs/
    architecture/
    api/
    diagrams/
    handoffs/
    decisions/
  .github/workflows/
  README.md
```

Use feature-oriented frontend folders. Keep generated API types in one place if they are generated from OpenAPI.

---

# 9. Suggested build order and dependency map

```text
Phase 1: Foundation + Identity
       |
       v
Phase 2: Restaurants + Menu + Discovery
       |
       v
Phase 3: Cart + Pricing + Coupons + Orders
       |
       v
Phase 4: Payments + Restaurant Operations + Delivery
       |
       v
Phase 5: Admin + Hardening + Testing + Portfolio
```

Parallel work is possible after Phase 1:
- Phase 2 backend catalogue and frontend shell can proceed in parallel if the API contract is agreed.
- In Phase 3, cart/order backend and checkout UI can proceed against a frozen contract and mocked API.
- In Phase 4, payment sandbox integration and delivery UI can proceed separately, but order-state ownership must remain centralized.
- Phase 5 QA can prepare test cases while features are being implemented.

Do not start dependent integration before contracts are stable.

---

# 10. Final release checklist

## Product
- [ ] Customer can register and log in.
- [ ] Customer can discover restaurants and view menus.
- [ ] Customer can manage an address and cart.
- [ ] Customer can place an order with server-calculated pricing.
- [ ] Customer can see order status and history.
- [ ] Restaurant owner can manage their own restaurant and orders.
- [ ] Delivery partner can update assigned deliveries.
- [ ] Admin can approve restaurants and investigate orders.

## Engineering
- [ ] PostgreSQL migrations work from an empty database.
- [ ] Redis is used only for justified workloads.
- [ ] Order creation is idempotent.
- [ ] Payment callbacks are verified and idempotent.
- [ ] Order state transitions are validated.
- [ ] Object-level authorization tests pass.
- [ ] No secrets are committed.
- [ ] Logs avoid sensitive data.
- [ ] CI runs backend and frontend tests.
- [ ] Docker-based local setup works.

## Portfolio
- [ ] README is complete.
- [ ] Architecture and ER diagrams are included.
- [ ] OpenAPI documentation is available.
- [ ] Screenshots and demo video are included.
- [ ] Known limitations are honestly documented.
- [ ] Resume claims are backed by implemented features and measurements.

---

# 11. Practical advice: what will make this project stand out

A generic restaurant listing UI is not impressive. The differentiating engineering work is:

1. **Correct checkout under failure:** price changes, unavailable items, duplicate requests, and concurrent coupon redemption are handled safely.
2. **Explicit state machines:** invalid order transitions are impossible through the API.
3. **Authorization beyond roles:** users cannot access another user's order, owners cannot access another restaurant, and delivery partners cannot update unassigned jobs.
4. **Payment correctness:** webhook signatures, idempotency, amount verification, and reconciliation are implemented.
5. **Evidence:** integration tests demonstrate the above behaviours, rather than README claims.
6. **Operational quality:** the project can be run from a clean clone and has useful logs, health checks, migrations, and CI.

Production deployment is deliberately deferred. If time is limited, cut features such as advanced maps, chat, recommendation algorithms, and analytics before cutting transaction correctness, authorization, tests, or local reproducibility.
