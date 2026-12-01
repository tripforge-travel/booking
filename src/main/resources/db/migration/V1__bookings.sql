create table bookings (
    id             uuid primary key,
    customer_id    varchar(64)  not null,
    status         varchar(16)  not null,
    currency       varchar(3)   not null,
    total_amount   numeric(12, 2),
    quote_id       varchar(64),
    charge_id      varchar(64),
    refund_id      varchar(64),
    fraud_score    integer,
    failure_reason varchar(255),
    created_at     timestamp with time zone not null,
    updated_at     timestamp with time zone not null
);

create index idx_bookings_customer on bookings (customer_id);
create index idx_bookings_charge on bookings (charge_id);

create table booking_items (
    booking_id  uuid        not null references bookings (id),
    position    integer     not null,
    item_type   varchar(16) not null,
    item_id     varchar(64) not null,
    quantity    integer     not null,
    hold_id     varchar(64),
    hold_status varchar(16) not null,
    primary key (booking_id, position)
);

create table booking_travellers (
    booking_id   uuid    not null references bookings (id),
    position     integer not null,
    traveller_id varchar(64),
    first_name   varchar(100),
    last_name    varchar(100),
    primary key (booking_id, position)
);
