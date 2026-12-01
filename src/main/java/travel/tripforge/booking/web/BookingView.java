package travel.tripforge.booking.web;

import travel.tripforge.booking.domain.Booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record BookingView(
        String id,
        String customerId,
        String status,
        BigDecimal totalAmount,
        String currency,
        List<Item> items,
        List<Traveller> travellers,
        String quoteId,
        String chargeId,
        String refundId,
        Integer fraudScore,
        String reason,
        Instant createdAt,
        Instant updatedAt) {

    public record Item(String type, String itemId, int quantity, LocalDate startDate, LocalDate endDate,
                       String holdId, String holdStatus) {
    }

    public record Traveller(String id, String firstName, String lastName) {
    }

    static BookingView of(Booking b) {
        return new BookingView(
                b.getId().toString(), b.getCustomerId(), b.getStatus().name(), b.getTotalAmount(), b.getCurrency(),
                b.getItems().stream()
                        .map(i -> new Item(i.getType().name(), i.getItemId(), i.getQuantity(), i.getStartDate(),
                                i.getEndDate(), i.getHoldId(), i.getHoldStatus().name()))
                        .toList(),
                b.getTravellers().stream()
                        .map(t -> new Traveller(t.getTravellerId(), t.getFirstName(), t.getLastName()))
                        .toList(),
                b.getQuoteId(), b.getChargeId(), b.getRefundId(), b.getFraudScore(), b.getFailureReason(),
                b.getCreatedAt(), b.getUpdatedAt());
    }
}
