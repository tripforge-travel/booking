package travel.tripforge.booking.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "customer_id", nullable = false)
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "quote_id")
    private String quoteId;

    @Column(name = "charge_id")
    private String chargeId;

    @Column(name = "refund_id")
    private String refundId;

    @Column(name = "fraud_score")
    private Integer fraudScore;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "booking_items", joinColumns = @JoinColumn(name = "booking_id"))
    @OrderColumn(name = "position")
    private List<BookingItem> items = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "booking_travellers", joinColumns = @JoinColumn(name = "booking_id"))
    @OrderColumn(name = "position")
    private List<Traveller> travellers = new ArrayList<>();

    protected Booking() {
    }

    public static Booking pending(String customerId, String currency, List<BookingItem> items) {
        Booking booking = new Booking();
        booking.customerId = customerId;
        booking.currency = currency;
        booking.status = BookingStatus.PENDING;
        booking.items.addAll(items);
        return booking;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Booking idempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
        return this;
    }

    public void priced(String quoteId, BigDecimal totalAmount, String currency) {
        this.quoteId = quoteId;
        this.totalAmount = totalAmount;
        if (currency != null) {
            this.currency = currency;
        }
    }

    public void travellers(List<Traveller> travellers) {
        this.travellers.clear();
        this.travellers.addAll(travellers);
    }

    public void scored(int score) {
        this.fraudScore = score;
    }

    public void charged(String chargeId) {
        this.chargeId = chargeId;
    }

    public void refunded(String refundId) {
        this.refundId = refundId;
    }

    public void confirm() {
        this.status = BookingStatus.CONFIRMED;
    }

    public void cancelling() {
        this.status = BookingStatus.CANCELLING;
    }

    public void backToConfirmed() {
        this.status = BookingStatus.CONFIRMED;
    }

    public void cancel(String reason) {
        this.status = BookingStatus.CANCELLED;
        this.failureReason = reason;
    }

    public UUID getId() {
        return id;
    }

    public String getCustomerId() {
        return customerId;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getQuoteId() {
        return quoteId;
    }

    public String getChargeId() {
        return chargeId;
    }

    public String getRefundId() {
        return refundId;
    }

    public Integer getFraudScore() {
        return fraudScore;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<BookingItem> getItems() {
        return items;
    }

    public List<Traveller> getTravellers() {
        return travellers;
    }
}
