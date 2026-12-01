-- The dates each item is held for: flight date, hotel check-in/check-out, car pick-up/drop-off.
alter table booking_items add column start_date date;
alter table booking_items add column end_date date;
