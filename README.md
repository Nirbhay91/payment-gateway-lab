# Payflow Lab — Payment Gateway Integration

A developer portfolio project by Nirbhay Kaushik demonstrating an original **mock payment gateway integration**: payment intents, secure webhook design, idempotency and refund state management.

> **Sandbox only.** Razorpay and Stripe are simulated provider labels, not live or test-mode SDK/API integrations. No card information, actual payment credentials, bank accounts, payment collection or real refunds are involved. The hosted dashboard is a client-side simulator; the Java server runs separately on localhost.

## Try the dashboard

[Open the live sandbox demo](https://payment-gateway-lab.acuteswordfish2048.chatgpt.site) or run `npm run preview` and visit `http://localhost:8000`. Create an intent for INR or USD, simulate success/failure, refund the successful transaction partially or fully, replay signed events from the event log, and test an invalid signature. Browser-only transactions are isolated in localStorage and can be reset.

## Engineering features

- Browser-only authentication and authorization demo: sample roles, short-lived demo session token, protected resource checks, and an audit log. This module is illustrative and is not a production identity provider or server-issued JWT.

- Java 21 / Spring Boot REST API, dependency-free Java payment core.
- Integer minor units instead of floating-point currency amounts; basic input validation.
- Provider-style simulated success/failure state transitions, partial/full refunds with remaining-balance checks.
- Create and refund idempotency keys with parameter-conflict detection.
- HMAC-SHA256 webhook signature over timestamp + raw request bytes, constant-time server comparison, 5-minute clock tolerance, deduplicated event IDs.
- Event log and transaction dashboard; lightweight responsive UI, no external tracking or payment fields.
- Local Java memory store (no production database), browser simulator data stored per visitor.
- Automated Node tests, Java core test script, JUnit and MockMvc test sources.

## Architecture

```mermaid
flowchart LR
    A[Checkout UI] -->|POST + idempotency key| B[Payment API]
    B --> C[Payment engine]
    B --> D[Mock provider]
    D -->|HMAC signed event| E[Webhook verifier]
    E -->|Validated event| C
    C --> F[In-memory payment and audit store]
    A -->|Refund request| C
```

State model: `PENDING → SUCCEEDED → PARTIALLY_REFUNDED → REFUNDED` or `PENDING → FAILED`. A successful payment can be fully refunded directly. Invalid transitions, over-refunds and duplicate requests are rejected or deduplicated.

## Run the Spring Boot server

Requires a full JDK 21 and Maven 3.9+. Run:

```sh
mvn test
mvn spring-boot:run
```

Visit http://localhost:8080. The application serves the same dashboard and detects the local REST API. Server-side state is volatile; restart or reset clears it. The server binds to loopback only, intentionally. If you need a reproducible test webhook key, supply your own random string of at least 32 bytes through the local environment variable `DEMO_WEBHOOK_SECRET`; otherwise the server generates one per run.

### Example API requests

```sh
curl -X POST http://localhost:8080/api/payments \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-101' \
  -d '{"reference":"ORD-101","amount":149900,"currency":"INR","provider":"RAZORPAY"}'
# Copy the returned payment ID to PAYMENT_ID, then:
curl -X POST "http://localhost:8080/api/payments/$PAYMENT_ID/simulate" \
  -H 'Content-Type: application/json' -d '{"outcome":"success"}'
curl -X POST "http://localhost:8080/api/payments/$PAYMENT_ID/refunds" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: refund-101' \
  -d '{"amount":49900}'
curl http://localhost:8080/api/payments
```

### API contract

| Method | Endpoint | Purpose |
|---|---|---|
| GET | /api/health | Mode and health |
| POST | /api/payments | Create intent (requires Idempotency-Key) |
| GET | /api/payments | List transactions and audit events |
| GET | /api/payments/{id} | Retrieve one intent |
| POST | /api/payments/{id}/simulate | Trigger signed mock webhook |
| POST | /api/webhooks/mock | Accept verified mock webhook |
| POST | /api/payments/{id}/refunds | Request refund (requires Idempotency-Key) |
| DELETE | /api/demo | Reset sandbox state |

The mock webhook expects raw JSON with eventId, paymentId and type, an `X-Demo-Timestamp` Unix timestamp, and an `X-Demo-Signature` hex HMAC-SHA256 digest of `timestamp.rawBody`.

## Tests

```sh
npm test                  # Browser simulator domain tests (Node 22+)
sh scripts/test-core.sh   # Java core checks (JDK 21)
mvn test                  # Java core and controller tests
```

## Production integration next steps

This prototype deliberately does not perform financial transactions. For real provider sandbox integration, implement provider-specific adapters using the official Stripe/Razorpay SDKs with merchant test credentials kept server-side. Use the actual provider-specific signature format, HTTPS callback endpoints, verified server-side order amounts, tokenized hosted checkout, authentication and authorization, persistent database transactions with unique keys, reconciliation, asynchronous processing, rate limits, audit retention, and deployment security controls. Never collect or store raw card data. The included mock HMAC protocol is illustrative and is not a substitute for either provider's official signature verification.

## Source layout

- `docs/` — static browser dashboard and local simulator, deployable independently
- `src/main/java/` — Java payment domain and Spring Boot API
- `src/test/java/` — Java core and API tests
- `scripts/` — standalone Java and Node validations

