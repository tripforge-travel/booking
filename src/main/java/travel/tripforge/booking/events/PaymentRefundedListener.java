package travel.tripforge.booking.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import travel.tripforge.booking.service.BookingService;

/** Consumes payment.refunded: a refund made outside a booking cancellation cancels the booking. */
@Component
public class PaymentRefundedListener {

    public static final String TOPIC = "payment.refunded";

    private static final Logger log = LoggerFactory.getLogger(PaymentRefundedListener.class);

    private final ObjectMapper json;
    private final BookingService bookings;

    public PaymentRefundedListener(ObjectMapper json, BookingService bookings) {
        this.json = json;
        this.bookings = bookings;
    }

    @KafkaListener(topics = TOPIC)
    public void onMessage(String payload) {
        PaymentRefundedEvent event;
        try {
            event = json.readValue(payload, PaymentRefundedEvent.class);
        } catch (JsonProcessingException e) {
            log.warn("skipping unreadable {} message: {}", TOPIC, e.getOriginalMessage());
            return;
        }
        bookings.paymentRefunded(event);
    }
}
