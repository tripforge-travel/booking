package travel.tripforge.booking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Base URLs of the services booking calls (from the {@code <NAME>_URL} env vars). */
@ConfigurationProperties("booking.clients")
public record ClientsProperties(
        String flights,
        String hotels,
        String cars,
        String pricing,
        String customer,
        String fraud,
        String payments) {
}
