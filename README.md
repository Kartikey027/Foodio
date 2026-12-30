# Foodio

[Open Foodio](https://foodio-ks027.vercel.app) · Browse the sample kitchens in Bareilly. Use a fictional address in Bareilly for checkout. Payments are simulated and orders are never delivered. The API may take a minute to wake up.

[![Checks](https://github.com/Kartikey027/Foodio/actions/workflows/checks.yml/badge.svg)](https://github.com/Kartikey027/Foodio/actions/workflows/checks.yml)

Foodio lets a customer order from an approved kitchen, follow preparation and delivery, and review the meal. Restaurant owners, administrators and delivery partners each have a separate workspace.

[40-second walkthrough](docs/walkthrough.mp4) · [Architecture, ER diagram, lifecycle and test report](docs/design.md) · [OpenAPI](docs/openapi.json) · [Postman](docs/Foodio.postman_collection.json)

![Restaurant search](docs/explore.png)

## Checkout and delivery

The React client submits an idempotency key with each order. The Spring Boot API reads current prices from PostgreSQL at checkout, so an older cached menu cannot determine the final bill. The payment gateway is simulated. No money changes hands.

## Run locally

Install JDK 21, Maven 3.9, Node 24 and Docker Compose v2. In a shell at the project root, set DB_PASSWORD to a private local password. Keep that value for future runs with the same database volume.

```sh
read -rs -p "Local database password: " DB_PASSWORD
export DB_PASSWORD
read -rs -p "Demo password (12–72 bytes): " DEMO_PASSWORD
export DEMO_PASSWORD
docker compose up -d
mvn -f backend/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
```

In another terminal run `cd frontend && npm ci && npm run dev`. Open http://localhost:5173 and create a customer account. Refresh the profile, sign out and sign back in. Vite forwards /api to port 8091. Local API docs live at http://localhost:8091/swagger-ui/index.html and health at http://localhost:8091/actuator/health.

Run `mvn -f backend/pom.xml test` for the H2-backed identity, payment and order tests and `cd frontend && npm test && npm run build` for the UI checks after npm ci. Stop local dependencies with `docker compose down` in the shell with DB_PASSWORD exported.

[Pizza photograph](https://images.unsplash.com/photo-1574071318508-1cdbab80d002) via Unsplash.

### Local roles

Set DEMO_PASSWORD (12–72 bytes) before the first local-profile startup to create admin@foodio.test, restaurant_owner@foodio.test, delivery_partner@foodio.test and customer@foodio.test. Existing logins are never overwritten. Use a separate browser tab for each role. Only use this with an isolated development database. Login is limited to 30 attempts per source IP per minute per process. The Vite proxy shares one IP. Display name changes issue a replacement session.

## Ordering walkthrough

1. As the restaurant owner, open Profile → Restaurant account. Create a restaurant, add a menu category and dish, then submit the restaurant. Daily hours are in India time. Equal opening and closing times mean 24 hours. Changing name or location requires renewed approval.
2. As admin, open Profile → Administrator account and approve it. Only active restaurants with at least one available dish appear in Explore. Public results are sorted and paginated. Blank-query menus cache for five minutes in Redis under the restaurant version, incremented in the same transaction as each edit. Checkout always reads the database.
3. As a customer, add a delivery address under Profile. The city must match the restaurant, ignoring case and surrounding spaces. Explore the menu and add a dish. Switching restaurants requires confirmation.
4. Review checkout. All prices are INR with a flat ₹35 delivery fee. WELCOME gives 15% off a ₹200 minimum, capped at ₹100. It is valid through 2030, once per customer and 1,000 times overall. An order consumes its coupon at creation, including failed and cancelled orders.
5. Place the order and choose a simulated payment result. No card or real money is involved. The local provider signs the event in memory. The backend verifies its signature, reference, amount, currency and state before changing the order. A pending order can be reopened from Orders. The same customer and Idempotency-Key always return the original order ID. The UI retains the key for retries of the current review.

The backend uses 15-minute bearer tokens. Refreshing the page restores the tab session. Logout invalidates all sessions for that account. API restart rotates the signing key unless JWT_KEY is set. CI uses disposable PostgreSQL and Redis services. For an equivalent database test, set TEST_DATABASE_URL and TEST_DATABASE_PASSWORD to a fresh, empty test database owned by food before running Maven tests. Never use your application database for this.

## Kitchen and delivery

- The customer can cancel while PLACED. The owner can accept or reject with a reason. Rejection and cancellation move the payment to REFUND_PENDING. An administrator can simulate a refund once.
- Under Orders, owners select Accept order → Start preparing → Ready for pickup. The daily summary uses the placement date in India time. Delivered revenue excludes delivery charges and discounts.
- Admins assign a free delivery partner to a ready order. A partner can handle one active assignment. Declining with a reason returns the order to the ready queue. Accept the assignment, confirm pickup, then mark delivered. The partner sees the delivery address only after pickup.
- Orders polls every seven seconds. Open an order to see its item snapshot and event timeline. Pickup and delivery use status updates only. This build uses a city delivery zone without maps or device tracking.
- The mock gateway runs inside the API. A signed in-process callback exercises verification and replay handling. There is no external payment endpoint, provider account or real refund. This is a local demo only.

## Reviews and operations

Customers open a delivered order and submit one review with a 1–5 star rating. The menu shows verified reviews. Hiding or restoring a review recalculates the public score immediately.

Admins can search accounts, revoke access, approve or suspend restaurants, rename cuisines and menu categories, create or disable coupons, moderate reviews, inspect order timelines, reassign before pickup and inspect the audit log. Summary shows request health, payment failures and cancellation data. Open Orders and search by ID or restaurant to investigate an issue.

![Delivered order](docs/delivery.png)
![Admin diagnostics](docs/operations.png)

## Configuration and checks

- Use [.env.example](.env.example) as a reference. Export variables in the shell running Maven. Compose reads its own environment. Flyway applies [migrations](backend/src/main/resources/db/migration) on startup.
- Readiness and liveness are available at /actuator/health/readiness and /actuator/health/liveness. API responses include X-Request-ID for matching structured logs.
- Login and registration allow 30 and 15 requests per minute per source IP. Checkout and placement share 60. Other POST requests share 120. Redis failure falls back to per-process counters. Vite users share a proxy IP.
- The prod profile requires JWT_KEY containing 32 random bytes encoded as Base64. Only the local profile seeds accounts. Keep credentials outside Git. In Postman set the email and password locally and run Login first. Do not share a collection containing live tokens.
- Run `npm audit` inside frontend for the dependency report. CI checks high-severity npm advisories. Use a new disposable test database for each PostgreSQL run.

## Limits and next steps

This build is for local evaluation. It uses simulated payments, city matching, daily hours and polling. There is no deployment, real GPS tracking or external payment reconciliation. The next improvements would be provider integration, weekday schedules, dedicated search indexing for larger catalogues and production session management. Small selectors such as addresses, categories and free drivers currently load as complete lists.
