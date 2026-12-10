# Payment Gateway (Java)

A payment gateway API that lets a merchant process a card payment through an acquiring bank
(simulated) and retrieve previous payments. Built for the
[Checkout.com payment gateway challenge](https://github.com/cko-recruitment/).

## Running it

Requirements: JDK 17, Docker.

```bash
docker-compose up -d              # bank simulator on :8080
./gradlew bootRun                 # gateway on :8090
./gradlew test                    # unit + MVC tests (no Docker needed)
./gradlew integrationTest         # end-to-end tests; starts its own simulator container (needs Docker running, not docker-compose)
```

API docs (Swagger UI): http://localhost:8090/swagger-ui/index.html. Every status code is documented
with its body and an example, and "Try it out" starts with a valid request.
Raw OpenAPI: http://localhost:8090/v3/api-docs

Health and metrics (management port 8091, see [Health and metrics](#health-and-metrics)):
http://localhost:8091/actuator/health/liveness, `/actuator/health/readiness`, `/actuator/prometheus`

### Postman

[`postman/payment-gateway.postman_collection.json`](postman/payment-gateway.postman_collection.json)
has 31 requests against `http://localhost:8090`, each with test assertions:

1. **Process and retrieve:** authorised, retrieved by id, declined.
2. **Idempotency:** first request, retry with the same key (200, same id), missing key, blank key.
3. **Validation (400 Rejected):** every field rule, wrong JSON types, malformed JSON, all fields missing.
4. **Bank failures:** card ending in 0 → 502.
5. **Retrieval errors:** unknown id and a non-UUID id → 404.

Import it in Postman (*File → Import*), start the simulator and the gateway, then run the whole
collection with the *Collection Runner*. Run it in order: "Get payment by id" and the idempotency
retry use ids saved by the requests before them. To point it at another port, change the
`baseUrl` collection variable.

## API

### `POST /payments`

```bash
curl -i -X POST localhost:8090/payments \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 7d3f0c1e-order-1234' \
  -d '{"card_number":"2222405343248877","expiry_month":4,"expiry_year":2027,
       "currency":"GBP","amount":1050,"cvv":"123"}'
```

```json
{"id":"5bb4dc32-2952-41df-a88b-ab77c1c77d12","status":"Authorized","card_number_last_four":"8877",
 "expiry_month":4,"expiry_year":2027,"currency":"GBP","amount":1050}
```

| Outcome | HTTP | Body |
|---|---|---|
| Bank authorised | `201 Created` + `Location` | payment, `status: "Authorized"` |
| Bank declined | `201 Created` + `Location` | payment, `status: "Declined"` |
| Invalid request | `400 Bad Request` | `{"status":"Rejected","errors":[...]}`. Bank not called, nothing stored. |
| Missing, blank or >255-char `Idempotency-Key` | `400 Bad Request` | `{"status":"Rejected","errors":["Idempotency-Key: ..."]}` |
| Same `Idempotency-Key` as an earlier payment (retry) | `200 OK` | the original payment, bank not called again |
| Same `Idempotency-Key`, first request still running | `409 Conflict` | error message |
| Bank's answer lost (timeout, dropped connection, unreadable response) | `202 Accepted` + `Location` | payment, `status: "Pending"`. Stored; reconciled later. |
| Bank returned an error / connection refused / unknown host | `502 Bad Gateway` | error message. Request never processed, nothing stored; safe to retry. |

### `GET /payments/{id}`

`200 OK` with the same payment shape, or `404 Not Found`.

### Validation

| Field | Rule |
|---|---|
| `card_number` | required, 14–19 numeric characters |
| `expiry_month` | required, 1–12 |
| `expiry_year` | required, 4 digits (`27` is rejected rather than guessed as 2027); month + year must not be in the past (a card is valid until the end of its expiry month, UTC) |
| `currency` | required, exactly `GBP`, `USD` or `EUR` (uppercase) |
| `amount` | required, integer of at least 1 in minor units (`1050` = £10.50). Decimals are rejected, not truncated. `0` is rejected (see [Zero amounts](#zero-amounts)). |
| `cvv` | required, 3–4 numeric characters |

All failing fields are reported together, as long as the JSON can be read. A value of the wrong
type, or an unsupported currency, stops the body from being read at all, so that error is reported
on its own (see below).

JSON types are strict: numbers must be JSON numbers and strings must be JSON strings. So
`"amount": "1050"`, `"amount": 10.5`, `"card_number": 2222405343248877` and `"cvv": 123` are all
rejected (`<field>: invalid value`) instead of being converted. That way a client bug can't silently
change a payment, and a CVV sent as a number can't lose its leading zero.

**Currency is an enum.** `Currency` (`GBP`, `USD`, `EUR`) is used in the request, the stored
payment, the response and the bank request, so an unsupported currency can't get past the edge of
the API. Anything else (`"JPY"`, `"gbp"`, `""`) is rejected with
`currency: must be one of GBP, USD, EUR`. Jackson would normally also accept a number and map it
by position (`"currency": 0` would become `GBP`); that is turned off, so numbers are rejected too.
Adding a currency is one line in the enum.

### Zero amounts

`amount: 0` is **rejected**. A zero-value payment almost always means a merchant bug (an empty
basket, a unit conversion that rounded down), and charging nothing through the bank is never what
was intended.

There are legitimate zero-amount cases, mainly **card verification**: checking that a card is
real and active before saving it for later, such as for a subscription or a free trial. That is a
different operation, so if it were needed I'd add it explicitly, for example a separate
`POST /payments/verifications` endpoint or a `"type": "verification"` field. I wouldn't relax the
rule for all payments, because that would let an accidental `0` through for normal payments. The
simulator has no notion of verification, so this is left out.

## Design decisions and assumptions

**Structure.** Controller → service → `AcquiringBankClient` (interface) → `BankSimulatorClient`
(RestTemplate). Swapping in a real acquirer, or mocking the bank in tests, only touches the client.
I kept the existing package layout and used Java records for the DTOs. I deliberately avoided extra
layers or frameworks, because the brief warns against over-engineering.

**Rejected vs Declined.** *Rejected* means the gateway refused the request itself, so no payment
exists. It is a `400` and is not stored. *Declined* is a real payment the bank turned down, so it
is stored and retrievable like an authorised one, and returned with `201`.

**Card data (PCI).** The full card number and CVV are never stored, returned or logged. Only the
last four digits are kept, as a string so `0123` keeps its leading zero. The request records
override `toString()` to mask the card number and CVV, so logging one by accident is safe. The CVV
is a string so `012` isn't turned into `12`.

**Bank failures: 502 vs Pending, and no automatic retries.** The deciding question is whether the
bank might have processed the payment:
- **Definitely not processed → `502`.** The bank returned an error status (e.g. the simulator's
  `503`), or the request never left (connection refused, unknown host). Nothing is stored and the
  merchant can safely retry.
- **Maybe processed → `202 Accepted`, status `Pending`.** A timeout, a connection dropped after
  sending, or a success response we couldn't read. The request may have reached the bank, which may
  have authorised it. The payment is stored as `Pending` with an id the merchant can query with
  `GET`. The JDK raises the same `SocketTimeoutException` for connect and read timeouts, so every
  timeout is treated as Pending rather than guessed from the exception message. Calling a connect
  timeout "Pending" is harmless; calling a read timeout "safe to retry" could double charge.

The gateway does not retry automatically. The bank API has no idempotency reference, and each call
returns a new authorisation code, so a blind retry could charge the card twice.

**Pending and reconciliation.** The brief lists only `Authorized` and `Declined` for payments that
reach the bank. `Pending` is a deliberate addition for the case where we genuinely don't know, and
it doesn't occur in normal operation. Resolving it needs the bank's help, which the simulator
doesn't provide (it has no status endpoint), so the reconciliation side is designed but not built:
1. Send the gateway's payment id to the bank as our reference on every request. The id is already
   generated before the bank is called.
2. A scheduled job picks up payments that have been `Pending` for more than a few minutes and asks
   the bank for their status by that reference. Alternatively, the bank pushes the final result to
   us with a webhook.
3. The payment moves to `Authorized` or `Declined`, and the merchant is notified with a webhook,
   or sees the new status on their next `GET`.

Building a scheduler with nothing to call would be code that only pretends to reconcile, so it's
left out.

**Idempotency.** `POST /payments` requires an `Idempotency-Key` header (any unique value per
payment, e.g. a UUID or the merchant's order id). This makes every merchant-side retry (network
blips, double clicks, timeouts) safe from double charging. The challenge's request format doesn't
mention it, but a payment endpoint that allows silent duplicates is the bigger risk, so a request
without the key is rejected with `400` before the bank is called.

A key that was already used returns the original payment's result (`200`) without calling the bank
again. The request body isn't compared: the key alone identifies the payment, and the merchant is
responsible for not reusing a key for a different payment. The key is claimed atomically with
`ConcurrentHashMap.putIfAbsent`, so two concurrent requests can't both reach the bank; the second
gets `409` until the first finishes. Authorized, Declined and Pending payments all keep the key, so
retrying a Pending payment returns the same Pending payment and never sends a second charge to the
bank. After a 400 or 502 nothing was processed, so the key is released and the merchant can retry.

**Storage.** In-memory `ConcurrentHashMap`s (the brief allows a test double). Data is lost on
restart, and nothing is scoped per merchant.

**Time.** "Now" comes from an injected `Clock` (UTC), so expiry logic is tested with a fixed date.

**JSON naming.** snake_case for requests and responses, consistent with the bank API.

## Health and metrics

Spring Boot Actuator runs on a separate **management port (8091)**, so health checks and metrics
aren't reachable through the public API port. Override it with `MANAGEMENT_SERVER_PORT`.

| Endpoint | Use |
|---|---|
| `/actuator/health/liveness` | The process is responsive. An orchestrator restarts the instance if this fails. |
| `/actuator/health/readiness` | The instance can take traffic. It deliberately doesn't check the bank: if the bank is down, every instance would go unready and merchants would get load balancer errors instead of our clear `502`. |
| `/actuator/prometheus` | All metrics, in Prometheus format, tagged `application="payment-gateway"`. |

**Metrics.** Most come from Spring for free. We add only what it can't know.

| Metric | Source | Answers |
|---|---|---|
| `http_server_requests_seconds` (by `uri`, `method`, `status`) | Spring | Request rate, 400 Rejected rate, 502 rate, 404 rate, our latency (p95/p99 via histograms) |
| `http_client_requests_seconds` (by `uri`, `status`, `exception`) | Spring, because `BankSimulatorClient` uses the injected `RestTemplateBuilder` | Bank latency and errors; timeouts appear under `exception` |
| `payments_processed_total{outcome=...}` | `PaymentMetrics` | Payments by outcome: `authorized`, `declined`, `pending`, `bank_unavailable`, `replayed` (Idempotency-Key retries). Rejected requests aren't payments; they show in `http_server_requests` with status 400. |
| `payments_pending` | `PaymentMetrics` (gauge) | Payments whose bank outcome is unknown, awaiting reconciliation |

Tags never contain payment ids, card digits or idempotency keys: every distinct tag value creates
a new time series, and card data must never leave the service.

**Alerts I'd set up** (not built; they belong in the monitoring system):
- `502` rate above a threshold for 5 minutes: the bank is failing.
- Bank p99 latency approaching the 10s read timeout: Pending payments are about to appear.
- `payments_pending` above 0 for longer than the reconciliation window: money in an unknown state.
- Sudden rise in the declined share: an issuer or fraud problem.

### Fixed in the provided skeleton
- `@RestController("api")` set a bean name, not a URL path, and there was no POST endpoint.
- The request model had `card_number_last_four` instead of the card number, and an `int` CVV.
- Expiry was sent to the bank as `4/2025` instead of `04/2025`. The bank's documented format is
  `MM/YYYY`, so single-digit months are now zero-padded and 10–12 are sent unchanged. The simulator
  only checks that `expiry_date` is present, so it accepted the old format; a real acquirer
  following that contract could reject it or misread it.
- The request's `toString()` printed the CVV.
- The repository used a non-thread-safe `HashMap`.

### What I'd add for production
- Persistent storage, with payments scoped to the authenticated merchant.
- Authentication (API keys / OAuth) and rate limiting.
- The reconciliation job or bank webhook for `Pending` payments, and merchant webhooks (see above).
- Expiry of idempotency keys (e.g. after 24h) and storing them alongside payments.
- Circuit breaker on the bank client, tracing (OpenTelemetry), a request id on every log line, and
  JSON logs.
- Currency-aware amount limits (e.g. minor-unit exponent per currency).

## Tests

- `PaymentGatewayControllerTest`: full HTTP behaviour through MockMvc with the bank mocked.
  Covers authorized, declined, pending (202, retrievable, retry doesn't call the bank again), 502,
  every validation rule on both sides of its boundary, wrong JSON types, empty strings, int
  overflow, empty/non-object bodies, wrong content type (all parameterised), missing/invalid
  Idempotency-Key, idempotency replay, key reuse and release, and retrieval.
- `BankSimulatorClientTest`: the bank wire format and how each bank failure is classified
  (`MockRestServiceServer`).
- `BankPaymentRequestTest`: expiry is sent as `MM/YYYY` (months 1, 4 and 9 padded; 10 and 12 unchanged).
- `BankFailureHandlingTest`: the whole app with the real bank client against a mocked bank
  endpoint. An unreadable or empty 200, a read timeout or a connection reset ends as `202 Pending`
  and is retrievable as Pending; a bank `503` ends as `502` with nothing stored.
- `ExpiryValidatorTest`: expiry boundaries with a fixed clock.
- `ApiDocumentationTest`: the OpenAPI document lists every status code with the right body schema,
  and the required Idempotency-Key header, so the docs can't drift from the API.
- `PaymentMetricsTest`: each outcome is counted once under the right tag, a replay isn't counted as
  a new payment, a rejected request isn't counted, and a Pending payment raises the gauge.
- `ActuatorEndpointsTest`: liveness and readiness are UP, Prometheus exposes the payment and HTTP
  metrics, and actuator is not reachable on the public API port.
- `IdempotencyStoreTest`: key lifecycle, including 20 concurrent requests where only one claims the key.
- `PaymentGatewayIntegrationTest` (`./gradlew integrationTest`): end-to-end against the real
  simulator (cards ending 7 → Authorized, 2 → Declined, 0 → 502). Testcontainers starts the same
  Mountebank image and `imposters/bank_simulator.ejs` as docker-compose, on a random port, and
  removes it afterwards. It's kept out of `./gradlew test` so the normal build doesn't need Docker.
