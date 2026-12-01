package travel.tripforge.booking.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import travel.tripforge.booking.domain.Booking;

/** Publishes booking.confirmed and booking.cancelled, keyed by booking id. */
@Component
public class BookingEvents {

    public static final String CONFIRMED = "booking.confirmed";
    public static final String CANCELLED = "booking.cancelled";

    private static final Logger log = LoggerFactory.getLogger(BookingEvents.class);

    private final KafkaTemplate<String, Object> kafka;

    public BookingEvents(KafkaTemplate<String, Object> kafka) {
        this.kafka = kafka;
    }

    public void confirmed(Booking booking) {
        publish(CONFIRMED, booking);
    }

    public void cancelled(Booking booking) {
        publish(CANCELLED, booking);
    }

    private void publish(String topic, Booking booking) {
        String key = booking.getId().toString();
        kafka.send(topic, key, BookingEvent.of(topic, booking))
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("could not publish {} for booking {}", topic, key, error);
                    }
                });
    }
}
