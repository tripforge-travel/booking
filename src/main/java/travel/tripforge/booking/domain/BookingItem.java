package travel.tripforge.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * One item of a booking. {@code startDate} is the flight date, the hotel check-in or the car pick-up;
 * {@code endDate} is the hotel check-out or the car drop-off (not used for a flight).
 */
@Embeddable
public class BookingItem {

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false)
    private ItemType type;

    @Column(name = "item_id", nullable = false)
    private String itemId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "hold_id")
    private String holdId;

    @Enumerated(EnumType.STRING)
    @Column(name = "hold_status", nullable = false)
    private HoldStatus holdStatus = HoldStatus.NONE;

    protected BookingItem() {
    }

    public BookingItem(ItemType type, String itemId, int quantity, LocalDate startDate, LocalDate endDate) {
        this.type = type;
        this.itemId = itemId;
        this.quantity = quantity;
        this.startDate = startDate;
        this.endDate = endDate;
    }

    /** What pricing charges for: seats for a flight, room-nights for a hotel, car-days for a car. */
    public int units() {
        if (type == ItemType.FLIGHT) {
            return quantity;
        }
        return quantity * (int) ChronoUnit.DAYS.between(startDate, endDate);
    }

    public void held(String holdId) {
        this.holdId = holdId;
        this.holdStatus = HoldStatus.HELD;
    }

    public void holdConfirmed() {
        this.holdStatus = HoldStatus.CONFIRMED;
    }

    public void holdReleased() {
        this.holdStatus = HoldStatus.RELEASED;
    }

    public boolean hasHold() {
        return holdId != null && (holdStatus == HoldStatus.HELD || holdStatus == HoldStatus.CONFIRMED);
    }

    public ItemType getType() {
        return type;
    }

    public String getItemId() {
        return itemId;
    }

    public int getQuantity() {
        return quantity;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public String getHoldId() {
        return holdId;
    }

    public HoldStatus getHoldStatus() {
        return holdStatus;
    }
}
