# booking

Owned by the **Booking** team (`tripforge-booking` namespace). Java 21, Spring Boot 3.3.5.

A booking is a trip of one or more items (flight, hotel, car) that goes from `PENDING` to `CONFIRMED` or
`CANCELLED`. booking runs the "Book a trip" checkout:

1. create the booking in `PENDING`;
2. place a hold on each item, for its dates, with `flights`, `hotels` or `cars` (`POST /holds`);
3. read each item's base fare from its inventory service (`GET /items/{id}`), get the final price in the
   booking's currency from `pricing` (`POST /quotes`) and the travellers from `customer`
   (`GET /customers/{id}/travellers`);
4. get a risk score from `fraud` (`POST /scores`); a `DECLINE` decision declines the booking;
5. charge the card through `payments` (`POST /charges`);
6. confirm each hold (`POST /holds/{id}/confirm`), mark the booking `CONFIRMED`, publish `booking.confirmed`.

If any step fails or says no, booking releases the holds it placed (`DELETE /holds/{id}`), refunds the charge
if one was made (`POST /refunds`), marks the booking `CANCELLED` with the reason, and publishes
`booking.cancelled`.

## API

| Endpoint | |
|---|---|
| `POST /bookings` | run the checkout. **201** confirmed; **422** declined (item unavailable, fraud, card declined); **502** a dependency failed. The body is the booking in every case (`status`, `reason`). With an `Idempotency-Key` header (1-64 characters, passed on by gateway), a repeat of the request gets the booking the first one made (409 while that one is still in progress). |
| `GET /bookings/{id}` | the booking, its items (with hold ids), travellers, charge and refund ids |
| `POST /bookings/{id}/cancel` | cancel a confirmed booking: refund the charge, mark `CANCELLED`, publish `booking.cancelled`. 409 if not confirmed; 502 (booking stays confirmed) if the refund fails |

```json
POST /bookings
{ "customerId": "cust-000042", "currency": "GBP",
  "items": [ { "type": "FLIGHT", "itemId": "FL00123", "quantity": 1, "startDate": "2027-03-12" },
             { "type": "HOTEL",  "itemId": "HT00077", "quantity": 1, "startDate": "2027-03-12", "endDate": "2027-03-19" },
             { "type": "CAR",    "itemId": "CR00009", "startDate": "2027-03-12", "endDate": "2027-03-19" } ],
  "payment": { "cardToken": "tok_visa" } }
```
`startDate` is the flight date, hotel check-in or car pick-up; `endDate` the check-out or drop-off (required
for hotels and cars). `quantity` (default 1) is seats, rooms or cars. The full agreed contracts are in
`platform-gitops/CONTRACTS.md`.

## Events (Kafka)

- publishes `booking.confirmed` and `booking.cancelled`, keyed by booking id:
  `{eventId, type, bookingId, customerId, status, totalAmount, currency, items[{type,itemId,quantity,startDate,endDate,holdId}], reason, occurredAt}`
- consumes `payment.refunded` (group `booking`): a refund of a confirmed booking made outside booking
  (e.g. by support) cancels the booking and publishes `booking.cancelled`; for an already cancelled booking
  it only records the refund id.

## Data

PostgreSQL (`bookings`, `booking_items`, `booking_travellers`), migrations in `src/main/resources/db/migration`.
On first start with an empty `bookings` table, past bookings are loaded in the background
(`booking.seed.past-bookings`, default 1,000; perf 1,000,000 across 200,000 customers).

## Configuration

| Env / property | |
|---|---|
| `FLIGHTS_URL`, `HOTELS_URL`, `CARS_URL`, `PRICING_URL`, `CUSTOMER_URL`, `FRAUD_URL`, `PAYMENTS_URL` | base URLs of the services booking calls |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | PostgreSQL; secret `DB_USERNAME`, `DB_PASSWORD` (`tripforge/perf/booking/db`) |
| `KAFKA_BOOTSTRAP` | set by the platform |
| `booking.seed.past-bookings`, `booking.seed.customers`, `booking.seed.batch-size` | test data |

Actuator on port 8080: `/actuator/health` (liveness/readiness), `/actuator/info` (git commit), `/actuator/env`,
`/actuator/prometheus`. Logs are JSON on stdout with the trace id (from the OpenTelemetry agent).

## Build

```
mvn -B -ntp verify   # with a JDK 21 as JAVA_HOME; target/app.jar
```
Deployed with the platform chart and `deploy/values.yaml` + `deploy/values-perf.yaml`.
