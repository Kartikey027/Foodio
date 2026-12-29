# Crave

A food delivery project following the [five-phase build plan](PLAN.md). React, TypeScript, Vite and Tailwind power the web app. The REST API is a Java 21 Spring Boot modular monolith.

## Run locally

Install JDK 21, Maven 3.9, Node 24 and Docker Compose v2. In a shell at the project root, set DB_PASSWORD to a private local password. Keep that value for future runs with the same database volume.

```sh
read -rs -p "Local database password: " DB_PASSWORD
export DB_PASSWORD
docker compose up -d
mvn -f backend/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
```

In another terminal run `cd frontend && npm ci && npm run dev`. Open http://localhost:5173 and create a customer account. Refresh the profile, sign out and sign back in. Vite forwards /api to port 8091. Local API docs live at http://localhost:8091/swagger-ui/index.html and health at http://localhost:8091/actuator/health.

Run `mvn -f backend/pom.xml test` for the H2-backed identity test and `cd frontend && npm test && npm run build` for the UI checks after npm ci. Stop local dependencies with `docker compose down` in the shell with DB_PASSWORD exported.

## Phase 1 in progress

- Registration always creates a customer. Passwords use BCrypt. Login issues a 15-minute bearer token held in tab session storage. Reload checks /api/v1/users/me. Logout revokes all sessions for that account. Restarting the API rotates its temporary signing key. No refresh tokens yet.
- PostgreSQL owns accounts via Flyway. Redis is available for later caching. No ordering or restaurant data is simulated.
- Customers can open Delivery addresses from Profile to add, edit and remove addresses. PATCH requires all four fields. Other roles have guarded account pages only.
- Next implement profile editing, automated PostgreSQL coverage, local role fixtures, session expiry handling, login throttling and consistent security error responses. Verify a clean checkout and CI before moving on.

## Later phases

2. Separate restaurant approval from menu availability. Test owner isolation and cache invalidation when menus change.
3. Enforce one restaurant per cart. Reprice at checkout, snapshot prices and protect order creation with a customer-scoped idempotency key and database transaction.
4. Verify sandbox callbacks and deduplicate events. Keep order transitions and history in one service shared by restaurant and delivery workflows.
5. Add audited admin controls, verified purchaser reviews, operational metrics and full journey tests. Deployment is outside this plan.

[Pizza photograph](https://images.unsplash.com/photo-1574071318508-1cdbab80d002) via Unsplash.

### Local roles

Set DEMO_PASSWORD (12–72 bytes) before the first local-profile startup to create admin@foodio.test, restaurant_owner@foodio.test, delivery_partner@foodio.test and customer@foodio.test. Existing logins are never overwritten. Use a separate browser tab for each role. Only use this with an isolated development database. Login is limited to 30 attempts per source IP per minute per process. The Vite proxy shares one IP. Display name changes issue a replacement session.
