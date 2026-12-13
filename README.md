# DukaanAI

Starter project for the DukaanAI Phase 1 foundation, using Java 25, Spring Boot, PostgreSQL, and Flyway.

## Requirements

- JDK 25
- PostgreSQL 15 or newer
- Maven Wrapper (included)

## Configure PostgreSQL

Create a database named `dukaanai` in your PostgreSQL installation. For example, using a local PostgreSQL role:

```sh
createdb dukaanai
```

If `createdb` is unavailable, create the database named `dukaanai` in pgAdmin or your PostgreSQL installer. The application connects using `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`; see [.env.example](.env.example). Export those values in your terminal before starting the application. Do not commit real passwords or `.env` files.

The database user needs permission to create tables in the database's `public` schema. On first startup, Flyway runs `src/main/resources/db/migration/V1__create_phase_one_schema.sql` and records the migration in `flyway_schema_history`. Do not manually rerun an already-applied migration; add a new numbered migration for later schema changes.

## Run locally

```sh
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
export DB_URL=jdbc:postgresql://localhost:5432/dukaanai
export DB_USERNAME=your_postgres_username
export DB_PASSWORD=your_postgres_password
./mvnw spring-boot:run
```

Check the app at `http://localhost:8080/api/v1` and health at `http://localhost:8080/actuator/health`.

## Phase 1 database foundation

The initial migration creates tables for:

- Businesses, users, business memberships, roles, and branches
- Product categories, units, products, and customer/supplier parties
- Sales invoices and lines, purchase invoices and lines
- Warehouses, stock balances, and append-only stock movements
- Payments and invoice allocations
- Accounts, journal entries, and journal lines
- Idempotency keys and audit logs

Money uses PostgreSQL `NUMERIC`, and tenant-owned records carry `business_id`. Unique and foreign-key constraints prevent common cross-business references. Application services must still derive business access from the authenticated user and post invoice, stock, payment, and journal changes in a single transaction. This starter does not yet implement login/registration endpoints or the transaction workflows.

## Test

```sh
./mvnw test
```

## GitHub

The project is intended to be pushed to `https://github.com/mithileshpathak125-design/dukanai.git`. Never add database credentials, tokens, or other secrets to Git.
