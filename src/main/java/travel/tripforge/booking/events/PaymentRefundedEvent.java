package travel.tripforge.booking.events;

import java.math.BigDecimal;
import java.time.Instant;

/** The payload of {@code payment.refunded}, published by payments. */
public record PaymentRefundedEvent(
        String eventId,
        String refundId,
        String chargeId,
        String bookingId,
        BigDecimal amount,
        String currency,
        String reason,
        Instant refundedAt) {
}
