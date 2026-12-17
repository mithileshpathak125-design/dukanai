# DukaanAI

DukaanAI Phase 1 backend, built with Java 25, Spring Boot MVC, PostgreSQL, and Flyway. APIs are organized by feature and use tenant-scoped JDBC persistence.

## Requirements and setup

- JDK 25
- PostgreSQL 15 or newer
- Maven Wrapper (included)

Create a PostgreSQL database named `dukaanai`, then copy `.env.example` to `.env` and set your local database username/password. `.env` is ignored by Git; do not commit credentials.

```sh
createdb dukaanai
cp .env.example .env
# Edit .env with your local PostgreSQL connection details.
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Flyway applies the numbered migrations on startup. Do not edit or rerun migrations that have already been applied; add a new migration for later schema changes.

The app listens on `http://localhost:8080`. Verify it at `http://localhost:8080/actuator/health`.

## Test with Postman

Import [`postman/DukaanAI Phase 1.postman_collection.json`](postman/DukaanAI%20Phase%201.postman_collection.json) into Postman and run the requests in order. The collection registers a new sample business, logs in, saves the bearer token and resource IDs, then exercises products, customers/suppliers, purchases, sales, PDF invoices, inventory, payments, and reports. The `PDF downloads and printing` folder has authenticated PDF exports for the data lists and reports. The registration request uses a generated test email; the password is a sample only and should not be reused.

Protected endpoints require `Authorization: Bearer <accessToken>`. Registration requires a unique owner phone number and email. Email/password login returns a 12-hour opaque bearer token. Phone/password login is allowed after the phone has been verified by OTP. A business ID is optional for login when the user has membership in exactly one business.

Phone OTP routes are provider-neutral. In the local Spring profile, use `123456` to verify a requested OTP or reset a password; no SMS is sent. The fixed code is disabled outside that profile. Other profiles return `503` until an `SmsOtpSender` provider bean is configured. Add provider credentials through deployment configuration, never source control. Challenges expire after five minutes, are limited to one request per phone per minute, and allow at most five attempts. Password reset uses the account's registered phone number and invalidates the user's existing sessions.

Manual user seeds should include an active business membership. Migration V5 normalizes valid raw phone values on existing users and on subsequent inserts or phone updates, while leaving duplicate phone numbers unavailable for phone login.

## Seed demo master data

After registering a business, replace `REPLACE_WITH_BUSINESS_UUID` in [`src/main/resources/db/seed/seed_demo_master_data.sql`](src/main/resources/db/seed/seed_demo_master_data.sql) with its active business ID and run the script manually. It inserts five demo rows for branches, categories, units, warehouses, parties, accounts, and products. The script is scoped to one business and can be rerun safely.

## API reference

All JSON APIs use the `/api/v1` prefix unless noted.

| Area | Routes |
|---|---|
| Health | `GET /actuator/health` |
| Business | `POST /businesses/register` |
| Authentication | `POST /auth/login` (email/password); `POST /auth/phone/login` (verified phone/password); `POST /auth/otp/request`, `POST /auth/otp/verify` (phone OTP); `POST /auth/password/reset/request`, `POST /auth/password/reset` (phone-verified password reset); `POST /auth/logout` |
| Units/categories | `GET, POST /units`; `GET /units/pdf`; `GET, POST /categories`; `GET /categories/pdf` |
| Products | `GET, POST /products`; `GET /products/pdf`; `PUT, DELETE /products/{productId}` |
| Customers/suppliers | `GET, POST /parties`; `GET /parties/pdf`; `PUT, DELETE /parties/{partyId}` |
| Sales | `POST, GET /sales/invoices`; `GET /sales/invoices/pdf`; `GET /sales/invoices/{invoiceId}`; `POST /sales/invoices/{invoiceId}/post`; `GET /sales/invoices/{invoiceId}/pdf` |
| Purchases | `POST, GET /purchases/invoices`; `GET /purchases/invoices/pdf`; `GET /purchases/invoices/{invoiceId}`; `GET /purchases/invoices/{invoiceId}/pdf`; `POST /purchases/invoices/{invoiceId}/post` |
| Inventory | `GET /inventory/warehouses`; `GET /inventory/warehouses/pdf`; `GET /inventory/stock`; `GET /inventory/stock/pdf`; `GET /inventory/products/{productId}/movements[/pdf]`; `POST /inventory/adjustments` |
| Payments | `POST /payments/receipts`; `POST /payments/outgoing`; `GET /payments`; `GET /payments/pdf`; `GET /payments/{paymentId}`; `GET /payments/{paymentId}/pdf` |
| Expenses | `POST, GET /expenses`; `GET /expenses/pdf` |
| Accounting | `GET /accounting/trial-balance`; `GET /accounting/trial-balance/pdf` |
| Audit | `GET /audit`; `GET /audit/pdf` |
| Reports | `GET /reports/dashboard[/pdf]`; `/reports/sales[/pdf]`; `/reports/purchases[/pdf]`; `/reports/receivables[/pdf]`; `/reports/payables[/pdf]`; `/reports/stock[/pdf]` |

Payment creation requires an `Idempotency-Key` header. Allocations can be empty for an advance, or can allocate some/all of the payment to posted invoices. Posting invoices updates stock and journal entries; payments update invoice balances and create corresponding journal entries. Inventory adjustments are quantity-only and cannot reduce stock below zero.

Expenses require an `Idempotency-Key` header and post to the business's Other expenses and cash/bank accounts. They do not calculate GST or input tax credit. The trial balance includes posted journal entries; party opening balances are not yet journalized. Verify accounting treatment with a qualified advisor before relying on these totals for statutory reporting.

Route write access is restricted by membership role: cashiers can create sales and receipts; inventory members can maintain catalog and stock; accountants can create purchases, outgoing payments, and expenses; managers and owners/admins can perform these workflows. Accounting and expense reads are limited to owner/admin/manager/accountant/auditor, and audit history to owner/admin/auditor. Role assignment and staff invitation workflows are not exposed in the UI yet.

For date-filtered reports and payment lists, use ISO dates such as `?fromDate=2026-01-01&toDate=2026-01-31`. Reports default to the current calendar month when dates are omitted.

PDF endpoints download files by default. Append `?inline=true` to open a PDF in a browser's built-in viewer, where it can be printed using the viewer's print action. PDF exports require the same bearer authentication as the JSON endpoints. Share-link functionality is not included.

## MVC structure

- `api`: Spring MVC controllers, validated request/response types, and problem responses
- `application`: business workflows and transactional services
- `domain`: domain request/result records
- `infrastructure`: PostgreSQL repositories using parameterized `JdbcClient` queries
- `security`: opaque bearer sessions and stateless Spring Security configuration

## Database

Flyway creates the tenant, catalog, invoice, inventory, payment, account/journal, idempotency, audit, and authentication tables. Tenant-owned queries derive `business_id` from the authenticated session rather than trusting request data. Passwords are adaptive hashes; access tokens are stored as SHA-256 digests.

## Tests

```sh
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
./mvnw test
```

## GitHub

The remote repository is `https://github.com/mithileshpathak125-design/dukanai.git`. Never add database credentials, tokens, or other secrets to Git.
