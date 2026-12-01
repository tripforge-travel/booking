package travel.tripforge.booking.seed;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** How many past bookings to load on first start (0 = none), spread over how many customers. */
@ConfigurationProperties("booking.seed")
public record SeedProperties(long pastBookings, int customers, int batchSize) {
}
