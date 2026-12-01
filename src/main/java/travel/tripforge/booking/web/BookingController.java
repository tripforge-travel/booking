package travel.tripforge.booking.web;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import travel.tripforge.booking.domain.BookingItem;
import travel.tripforge.booking.service.BookingService;

import java.util.UUID;

@RestController
@RequestMapping("/bookings")
public class BookingController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final BookingService bookings;

    public BookingController(BookingService bookings) {
        this.bookings = bookings;
    }

    /**
     * Runs the whole checkout. 201 when confirmed; 422 when a step declined (item unavailable, fraud, card);
     * 502 when a dependency failed. The body is the booking in every case.
     */
    @PostMapping
    public ResponseEntity<BookingView> create(@Valid @RequestBody CreateBookingRequest request,
                                              @RequestHeader(value = IDEMPOTENCY_KEY, required = false) String idempotencyKey) {
        if (idempotencyKey != null && (idempotencyKey.isBlank() || idempotencyKey.length() > 64)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, IDEMPOTENCY_KEY + " must be 1 to 64 characters");
        }
        BookingService.Result result = bookings.create(new BookingService.NewBooking(
                request.customerId(), request.currency(),
                request.items().stream()
                        .map(i -> new BookingItem(i.type(), i.itemId(), i.quantityOrOne(), i.startDate(),
                                i.endDateOrNone()))
                        .toList(),
                request.payment().cardToken(), idempotencyKey));
        HttpStatus status = switch (result.outcome()) {
            case CONFIRMED -> HttpStatus.CREATED;
            case DECLINED -> HttpStatus.UNPROCESSABLE_ENTITY;
            case FAILED -> HttpStatus.BAD_GATEWAY;
        };
        return ResponseEntity.status(status).body(BookingView.of(result.booking()));
    }

    @GetMapping("/{id}")
    public BookingView get(@PathVariable UUID id) {
        return BookingView.of(bookings.get(id));
    }

    @PostMapping("/{id}/cancel")
    public BookingView cancel(@PathVariable UUID id) {
        return BookingView.of(bookings.cancel(id));
    }
}
