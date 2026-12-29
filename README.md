# Foodio

A food delivery project following the [five-phase build plan](PLAN.md). React, TypeScript, Vite and Tailwind power the web app. The REST API is a Java 21 Spring Boot modular monolith.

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

The backend uses 15-minute bearer tokens. Refreshing the page restores the tab session. Logout invalidates all sessions for that account. API restart rotates the local signing key. CI uses disposable PostgreSQL and Redis services. For an equivalent database test, set TEST_DATABASE_URL and TEST_DATABASE_PASSWORD to a fresh, empty test database owned by food before running Maven tests. Never use your application database for this.

## Phase 4 operations

- The customer can cancel while PLACED. The owner can accept or reject with a reason. Rejection and cancellation move the payment to REFUND_PENDING. An administrator can simulate a refund once.
- Under Orders, owners select Accept order → Start preparing → Ready for pickup. The daily summary uses the placement date in India time. Delivered revenue excludes delivery charges and discounts.
- Admins assign a free delivery partner to a ready order. A partner can handle one active assignment. Declining with a reason returns the order to the ready queue. Accept the assignment, confirm pickup, then mark delivered. The partner sees the delivery address only after pickup.
- Orders polls every seven seconds. Open an order to see its item snapshot and event timeline. Pickup and delivery use status updates only. This build uses a city delivery zone without maps or device tracking.
- The mock gateway runs inside the API. A signed in-process callback exercises verification and replay handling. There is no external payment endpoint, provider account or real refund. This is a local demo only.

### Technical limits

Search uses case-insensitive substring matching and relational indexes. Rating counts stay at zero until the review phase. Category creation and item editing are available. Category renaming, per-weekday hours, production configuration, dedicated payment reconciliation jobs and Phase 5 administration remain outside this build. Order history loads the account's entire queue, suitable for small local datasets. No deployment is configured.
