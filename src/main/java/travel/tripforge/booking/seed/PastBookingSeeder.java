package travel.tripforge.booking.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Loads past bookings when the bookings table is empty, in the background after start-up so the
 * pod becomes ready straight away. Ids are derived from the row number and inserts skip existing
 * rows, so several replicas starting together do not load the data twice.
 */
@Component
public class PastBookingSeeder {

    private static final Logger log = LoggerFactory.getLogger(PastBookingSeeder.class);
    private static final String[] CURRENCIES = {"GBP", "USD", "EUR"};
    /** Item type, id prefix and catalog size: ids as the inventory services generate them (FL00001, ...). */
    private static final String[][] ITEMS = {{"FLIGHT", "FL", "2000"}, {"HOTEL", "HT", "5000"}, {"CAR", "CR", "1500"}};

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SeedProperties props;

    public PastBookingSeeder(JdbcTemplate jdbc, TransactionTemplate tx, SeedProperties props) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.props = props;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (props.pastBookings() <= 0) {
            return;
        }
        Thread.ofPlatform().name("past-booking-seeder").daemon().start(this::seedIfEmpty);
    }

    void seedIfEmpty() {
        try {
            Long count = jdbc.queryForObject("select count(*) from bookings", Long.class);
            if (count != null && count > 0) {
                log.info("bookings table has {} rows; not loading past bookings", count);
                return;
            }
            long started = System.nanoTime();
            log.info("loading {} past bookings", props.pastBookings());
            for (long from = 0; from < props.pastBookings(); from += props.batchSize()) {
                long to = Math.min(from + props.batchSize(), props.pastBookings());
                long batchStart = from;
                tx.executeWithoutResult(status -> insertBatch(batchStart, to));
            }
            log.info("loaded {} past bookings in {}s", props.pastBookings(),
                    Duration.ofNanos(System.nanoTime() - started).toSeconds());
        } catch (RuntimeException e) {
            log.error("loading past bookings failed", e);
        }
    }

    private void insertBatch(long from, long to) {
        List<Object[]> bookings = new ArrayList<>();
        List<Object[]> items = new ArrayList<>();
        Instant now = Instant.now();
        for (long n = from; n < to; n++) {
            SplittableRandom random = new SplittableRandom(n);
            UUID id = UUID.nameUUIDFromBytes(("past-booking-" + n).getBytes(StandardCharsets.UTF_8));
            String customerId = "cust-%06d".formatted(random.nextInt(Math.max(1, props.customers())) + 1);
            boolean cancelled = random.nextInt(10) == 0;
            Timestamp created = Timestamp.from(now.minus(Duration.ofMinutes(random.nextLong(365L * 24 * 60))));
            BigDecimal total = BigDecimal.valueOf(150 + random.nextInt(4000)).setScale(2, RoundingMode.HALF_UP);
            bookings.add(new Object[]{id, customerId, cancelled ? "CANCELLED" : "CONFIRMED",
                    CURRENCIES[random.nextInt(CURRENCIES.length)], total, "past-quote-" + n, "past-charge-" + n,
                    cancelled ? "past-refund-" + n : null, random.nextInt(40),
                    cancelled ? "cancelled by customer" : null, created, created});
            int itemCount = 1 + random.nextInt(ITEMS.length);
            for (int p = 0; p < itemCount; p++) {
                String itemId = "%s%05d".formatted(ITEMS[p][1], 1 + random.nextInt(Integer.parseInt(ITEMS[p][2])));
                items.add(new Object[]{id, p, ITEMS[p][0], itemId, 1,
                        "past-hold-" + n + "-" + p, cancelled ? "RELEASED" : "CONFIRMED"});
            }
        }
        jdbc.batchUpdate("""
                insert into bookings (id, customer_id, status, currency, total_amount, quote_id, charge_id,
                                      refund_id, fraud_score, failure_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing""", bookings);
        jdbc.batchUpdate("""
                insert into booking_items (booking_id, position, item_type, item_id, quantity, hold_id, hold_status)
                values (?, ?, ?, ?, ?, ?, ?) on conflict do nothing""", items);
    }
}
