package travel.tripforge.booking.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import travel.tripforge.booking.domain.ItemType;

import java.time.LocalDate;
import java.util.List;

public record CreateBookingRequest(
        @NotBlank String customerId,
        @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotEmpty @Valid List<Item> items,
        @NotNull @Valid Payment payment) {

    /**
     * {@code startDate}: the flight date, hotel check-in or car pick-up. {@code endDate}: the hotel check-out or
     * car drop-off (required for hotels and cars, ignored for flights). {@code quantity}: seats, rooms or cars.
     */
    public record Item(@NotNull ItemType type, @NotBlank String itemId, @Min(1) Integer quantity,
                       @NotNull LocalDate startDate, LocalDate endDate) {
        int quantityOrOne() {
            return quantity == null ? 1 : quantity;
        }

        LocalDate endDateOrNone() {
            return type == ItemType.FLIGHT ? null : endDate;
        }

        @AssertTrue(message = "endDate must be after startDate for a hotel or car")
        boolean isStayValid() {
            return type == null || type == ItemType.FLIGHT || startDate == null
                    || (endDate != null && endDate.isAfter(startDate));
        }
    }

    public record Payment(@NotBlank String cardToken) {
    }
}
