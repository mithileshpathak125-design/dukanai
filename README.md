# DukaanAI

DukaanAI Phase 1 foundation, using Java 25, Spring Boot, PostgreSQL, and Flyway. The backend uses Spring MVC REST controllers and a package-by-feature structure.

## Requirements

- JDK 25
- PostgreSQL 15 or newer
- Maven Wrapper (included)

## Configure PostgreSQL

Create a database named `dukaanai` in your PostgreSQL installation. For example, using a local PostgreSQL role:

```sh
createdb dukaanai
```

If `createdb` is unavailable, create the database named `dukaanai` in pgAdmin or your PostgreSQL installer. Copy `.env.example` to `.env` and set your PostgreSQL username and password in `.env`. Spring Boot loads this local file automatically. `.env` is ignored by Git; never commit real passwords or share them in chat.

The database user needs permission to create tables in the database's `public` schema. On first startup, Flyway runs `src/main/resources/db/migration/V1__create_phase_one_schema.sql` and records the migration in `flyway_schema_history`. Do not manually rerun an already-applied migration; add a new numbered migration for later schema changes.

## Run locally

```sh
cp .env.example .env
# Edit .env and replace the username/password placeholders with your local PostgreSQL credentials.
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
./mvnw spring-boot:run
```

Check the app at `http://localhost:8080/api/v1` and health at `http://localhost:8080/actuator/health`.

## MVC structure

Business registration is organized by feature and responsibility:

- `business/api`: Spring MVC controller, validated request/response DTOs, and RFC 9457-style problem responses
- `business/application`: transactional registration use case and password encoding
- `business/domain`: business registration data and result models
- `business/infrastructure`: PostgreSQL persistence using parameterized `JdbcClient` queries
- `business/config`: shared password encoder configuration

`POST /api/v1/businesses/register` creates the business, hashes the owner password, creates the owner membership and default branch/warehouse, and records an audit event in one database transaction. Validation errors return `400`; duplicate emails or database uniqueness conflicts return `409`. Passwords and password hashes are never returned in API responses.

## Phase 1 database foundation

The initial migration creates tables for:

- Businesses, users, business memberships, roles, and branches
- Product categories, units, products, and customer/supplier parties
- Sales invoices and lines, purchase invoices and lines
- Warehouses, stock balances, and append-only stock movements
- Payments and invoice allocations
- Accounts, journal entries, and journal lines
- Idempotency keys and audit logs

Money uses PostgreSQL `NUMERIC`, and tenant-owned records carry `business_id`. Unique and foreign-key constraints prevent common cross-business references. Application services must still derive business access from the authenticated user and post invoice, stock, payment, and journal changes in a single transaction. Login, products/customers, sales, purchases, invoicing, inventory, payments, and reporting workflows remain to be implemented.

## Test

```sh
./mvnw test
```

## GitHub

The project is intended to be pushed to `https://github.com/mithileshpathak125-design/dukanai.git`. Never add database credentials, tokens, or other secrets to Git.
