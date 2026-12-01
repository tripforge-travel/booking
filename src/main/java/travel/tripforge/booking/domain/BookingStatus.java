package travel.tripforge.booking.domain;

public enum BookingStatus {
    PENDING,
    CONFIRMED,
    /** A customer cancellation is in progress (refund requested, not yet answered). */
    CANCELLING,
    CANCELLED
}
