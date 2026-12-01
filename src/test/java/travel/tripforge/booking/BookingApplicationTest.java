package travel.tripforge.booking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** The whole application on H2 (no broker; listeners do not start): actuator endpoints are exposed. */
@AutoConfigureObservability
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:booking;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.kafka.listener.auto-startup=false",
        "booking.seed.past-bookings=0"
})
class BookingApplicationTest {

    @Autowired
    TestRestTemplate http;

    @Test
    void exposesHealthProbesAndPrometheus() {
        assertThat(http.getForEntity("/actuator/health/readiness", String.class).getStatusCode().value()).isEqualTo(200);
        assertThat(http.getForEntity("/actuator/health/liveness", String.class).getStatusCode().value()).isEqualTo(200);
        assertThat(http.getForObject("/actuator/prometheus", String.class))
                .contains("jvm_memory_used_bytes")
                .contains("hikaricp_connections");
        assertThat(http.getForEntity("/actuator/info", String.class).getStatusCode().value()).isEqualTo(200);
        assertThat(http.getForEntity("/actuator/env", String.class).getStatusCode().value()).isEqualTo(200);
    }
}
