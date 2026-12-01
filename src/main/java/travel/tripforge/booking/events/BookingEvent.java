package travel.tripforge.booking.events;

import travel.tripforge.booking.domain.Booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The payload of {@code booking.confirmed} and {@code booking.cancelled}. */
public record BookingEvent(
        String eventId,
        String type,
        String bookingId,
        String customerId,
        String status,
        BigDecimal totalAmount,
        String currency,
        List<Item> items,
        String reason,
        Instant occurredAt) {

    /** Dates are ISO strings ({@code 2027-03-12}); {@code endDate} is null for a flight. */
    public record Item(String type, String itemId, int quantity, String startDate, String endDate, String holdId) {
    }

    static BookingEvent of(String type, Booking booking) {
        return new BookingEvent(
                UUID.randomUUID().toString(),
                type,
                booking.getId().toString(),
                booking.getCustomerId(),
                booking.getStatus().name(),
                booking.getTotalAmount(),
                booking.getCurrency(),
                booking.getItems().stream()
                        .map(i -> new Item(i.getType().name(), i.getItemId(), i.getQuantity(), iso(i.getStartDate()),
                                iso(i.getEndDate()), i.getHoldId()))
                        .toList(),
                booking.getFailureReason(),
                Instant.now());
    }

    private static String iso(LocalDate date) {
        return date == null ? null : date.toString();
    }
}
