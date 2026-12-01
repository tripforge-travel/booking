package travel.tripforge.booking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import travel.tripforge.booking.client.CustomerClient;
import travel.tripforge.booking.client.FraudClient;
import travel.tripforge.booking.client.InventoryClient;
import travel.tripforge.booking.client.PaymentsClient;
import travel.tripforge.booking.client.PricingClient;
import travel.tripforge.booking.domain.Booking;
import travel.tripforge.booking.domain.BookingItem;
import travel.tripforge.booking.domain.BookingRepository;
import travel.tripforge.booking.domain.BookingStatus;
import travel.tripforge.booking.domain.Traveller;
import travel.tripforge.booking.events.BookingEvents;
import travel.tripforge.booking.events.PaymentRefundedEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The "Book a trip" journey: pending, holds, final price, travellers, fraud score, charge, confirm.
 * If any step fails, the holds placed are released, a charge made is refunded and the booking is cancelled.
 */
@Service
public class BookingService {

    public enum Outcome {
        /** Every step succeeded. */
        CONFIRMED,
        /** A step said no: an item is not available, fraud declined, the card was declined. */
        DECLINED,
        /** A step could not be completed: a dependency failed or did not answer. */
        FAILED
    }

    public record Result(Booking booking, Outcome outcome) {
    }

    /** @param idempotencyKey the client's {@code Idempotency-Key}, if it sent one */
    public record NewBooking(String customerId, String currency, List<BookingItem> items, String cardToken,
                             String idempotencyKey) {

        public NewBooking(String customerId, String currency, List<BookingItem> items, String cardToken) {
            this(customerId, currency, items, cardToken, null);
        }
    }

    /** A step's "no": the booking is cancelled with this reason. */
    static class Declined extends RuntimeException {
        Declined(String reason) {
            super(reason);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final BookingRepository repository;
    private final InventoryClient inventory;
    private final PricingClient pricing;
    private final CustomerClient customers;
    private final FraudClient fraud;
    private final PaymentsClient payments;
    private final BookingEvents events;

    public BookingService(BookingRepository repository, InventoryClient inventory, PricingClient pricing,
                          CustomerClient customers, FraudClient fraud, PaymentsClient payments,
                          BookingEvents events) {
        this.repository = repository;
        this.inventory = inventory;
        this.pricing = pricing;
        this.customers = customers;
        this.fraud = fraud;
        this.payments = payments;
        this.events = events;
    }

    @Transactional
    public Result create(NewBooking request) {
        // a repeated request (same Idempotency-Key) gets the booking the first one made
        if (request.idempotencyKey() != null) {
            Optional<Booking> earlier = repository.findByIdempotencyKey(request.idempotencyKey());
            if (earlier.isPresent()) {
                return repeated(earlier.get());
            }
        }
        // 2. the booking starts in "pending"
        Booking booking = repository.save(Booking.pending(request.customerId(), request.currency(), request.items())
                .idempotencyKey(request.idempotencyKey()));
        String bookingId = booking.getId().toString();
        try {
            // 3. a hold on each item
            for (BookingItem item : booking.getItems()) {
                InventoryClient.HoldResponse hold = inventory.hold(bookingId, item);
                item.held(hold.id());
            }
            booking = repository.save(booking);

            // 4. the final price (each item's base fare from its inventory service) and the travellers
            List<PricingClient.QuoteItem> toPrice = new ArrayList<>();
            for (BookingItem item : booking.getItems()) {
                InventoryClient.ItemResponse fare = inventory.item(item.getType(), item.getItemId());
                toPrice.add(new PricingClient.QuoteItem(item.getType().name(), item.getItemId(), fare.fare(),
                        fare.currency(), item.units()));
            }
            PricingClient.QuoteResponse quote = pricing.quote(new PricingClient.QuoteRequest(
                    booking.getCustomerId(), booking.getCurrency(), toPrice));
            booking.priced(quote.id(), quote.total(), quote.currency());
            booking.travellers(customers.travellers(booking.getCustomerId()).stream()
                    .map(t -> new Traveller(t.id(), t.firstName(), t.lastName()))
                    .toList());
            booking = repository.save(booking);

            // 5. the fraud score; a high score declines the booking
            FraudClient.ScoreResponse score = fraud.score(new FraudClient.ScoreRequest(bookingId,
                    booking.getCustomerId(), booking.getTotalAmount(), booking.getCurrency(), request.cardToken(),
                    booking.getItems().size()));
            booking.scored(score.score());
            if (score.declined()) {
                throw new Declined("fraud declined (score " + score.score() + ")");
            }

            // 6. charge the card
            PaymentsClient.ChargeResponse charge = payments.charge(new PaymentsClient.ChargeRequest(bookingId,
                    booking.getCustomerId(), booking.getTotalAmount(), booking.getCurrency(), request.cardToken()));
            if (!charge.approved()) {
                throw new Declined("payment declined" + (charge.declineCode() == null ? "" : " (" + charge.declineCode() + ")"));
            }
            booking.charged(charge.id());
            booking = repository.save(booking);

            // 7. confirm each hold, confirm the booking, tell everyone
            for (BookingItem item : booking.getItems()) {
                inventory.confirm(item.getType(), item.getHoldId());
                item.holdConfirmed();
            }
            booking.confirm();
            booking = repository.save(booking);
            events.confirmed(booking);
            log.info("booking {} confirmed", bookingId);
            return new Result(booking, Outcome.CONFIRMED);
        } catch (Declined e) {
            return new Result(cancelCheckout(booking, e.getMessage()), Outcome.DECLINED);
        } catch (HttpClientErrorException e) {
            // a 4xx from a dependency: it refused the step (e.g. 409 item no longer available)
            return new Result(cancelCheckout(booking, describe(e)), Outcome.DECLINED);
        } catch (RuntimeException e) {
            log.warn("booking {} failed: {}", bookingId, e.toString());
            return new Result(cancelCheckout(booking, describe(e)), Outcome.FAILED);
        }
    }

    private static Result repeated(Booking earlier) {
        return switch (earlier.getStatus()) {
            case CONFIRMED -> new Result(earlier, Outcome.CONFIRMED);
            case CANCELLED -> new Result(earlier, Outcome.DECLINED);
            default -> throw new ConflictException("booking " + earlier.getId() + " for this Idempotency-Key is "
                    + earlier.getStatus());
        };
    }

    /** 8. Release the holds placed, refund a charge if one was made, mark the booking cancelled. */
    private Booking cancelCheckout(Booking booking, String reason) {
        String bookingId = booking.getId().toString();
        for (BookingItem item : booking.getItems()) {
            if (!item.hasHold()) {
                continue;
            }
            try {
                inventory.release(item.getType(), item.getHoldId());
                item.holdReleased();
            } catch (RuntimeException e) {
                log.warn("booking {}: could not release {} hold {}: {}", bookingId, item.getType(),
                        item.getHoldId(), e.toString());
            }
        }
        if (booking.getChargeId() != null && booking.getRefundId() == null) {
            try {
                PaymentsClient.RefundResponse refund = payments.refund(new PaymentsClient.RefundRequest(
                        booking.getChargeId(), booking.getTotalAmount(), "booking failed: " + reason));
                booking.refunded(refund.id());
            } catch (RuntimeException e) {
                log.error("booking {}: could not refund charge {}: {}", bookingId, booking.getChargeId(),
                        e.toString());
            }
        }
        booking.cancel(truncate(reason));
        booking = repository.save(booking);
        events.cancelled(booking);
        log.info("booking {} cancelled: {}", bookingId, reason);
        return booking;
    }

    public Booking get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("booking " + id + " not found"));
    }

    /** A customer cancellation of a confirmed booking: refund the charge, cancel, publish booking.cancelled. */
    public Booking cancel(UUID id) {
        Booking booking = get(id);
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new ConflictException("booking " + id + " is " + booking.getStatus() + ", only a confirmed booking can be cancelled");
        }
        booking.cancelling();
        booking = repository.save(booking);
        if (booking.getChargeId() != null) {
            try {
                PaymentsClient.RefundResponse refund = payments.refund(new PaymentsClient.RefundRequest(
                        booking.getChargeId(), booking.getTotalAmount(), "cancelled by customer"));
                booking.refunded(refund.id());
            } catch (RuntimeException e) {
                booking.backToConfirmed();
                repository.save(booking);
                throw new DownstreamException("refund failed, booking " + id + " is still confirmed", e);
            }
        }
        booking.cancel("cancelled by customer");
        booking = repository.save(booking);
        events.cancelled(booking);
        return booking;
    }

    /** payment.refunded: record the refund; a refund of a confirmed booking (made outside booking) cancels it. */
    public void paymentRefunded(PaymentRefundedEvent event) {
        Optional<Booking> found = findForRefund(event);
        if (found.isEmpty()) {
            log.debug("payment.refunded {} matches no booking", event.refundId());
            return;
        }
        Booking booking = found.get();
        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            booking.refunded(event.refundId());
            booking.cancel("payment refunded");
            booking = repository.save(booking);
            events.cancelled(booking);
            log.info("booking {} cancelled: its payment was refunded", booking.getId());
        } else if (booking.getRefundId() == null && booking.getStatus() == BookingStatus.CANCELLED) {
            booking.refunded(event.refundId());
            repository.save(booking);
        }
    }

    private Optional<Booking> findForRefund(PaymentRefundedEvent event) {
        if (event.bookingId() != null) {
            try {
                return repository.findById(UUID.fromString(event.bookingId()));
            } catch (IllegalArgumentException e) {
                // not one of ours; fall back to the charge
            }
        }
        return event.chargeId() == null ? Optional.empty() : repository.findByChargeId(event.chargeId());
    }

    private static String describe(RuntimeException e) {
        if (e instanceof HttpClientErrorException http) {
            return "declined by dependency: " + http.getStatusCode().value() + " " + http.getStatusText();
        }
        return "failed: " + e.getClass().getSimpleName() + ": " + e.getMessage();
    }

    private static String truncate(String reason) {
        return reason == null || reason.length() <= 255 ? reason : reason.substring(0, 255);
    }
}
