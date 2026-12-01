-- The client's Idempotency-Key (passed on by gateway): a repeated POST /bookings with the same key
-- answers with the booking it already made instead of running the checkout again.
alter table bookings add column idempotency_key varchar(64);
