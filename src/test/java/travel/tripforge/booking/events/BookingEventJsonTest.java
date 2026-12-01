package travel.tripforge.booking.events;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.test.util.ReflectionTestUtils;
import travel.tripforge.booking.domain.Booking;
import travel.tripforge.booking.domain.BookingItem;
import travel.tripforge.booking.domain.ItemType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The booking.confirmed / booking.cancelled payload as the Kafka JsonSerializer writes it (see CONTRACTS.md). */
class BookingEventJsonTest {

    @Test
    void payloadHasTheAgreedFields() throws Exception {
        Booking booking = Booking.pending("cust-000001", "GBP", List.of(
                new BookingItem(ItemType.FLIGHT, "FL00001", 1, LocalDate.of(2027, 3, 12), null),
                new BookingItem(ItemType.HOTEL, "HT00001", 1, LocalDate.of(2027, 3, 12), LocalDate.of(2027, 3, 19))));
        ReflectionTestUtils.setField(booking, "id", UUID.fromString("00000000-0000-0000-0000-000000000001"));
        booking.getItems().get(0).held("h-1");
        booking.priced("q-1", new BigDecimal("812.40"), "GBP");
        booking.confirm();

        byte[] bytes;
        try (JsonSerializer<Object> serializer = new JsonSerializer<>()) {
            bytes = serializer.serialize(BookingEvents.CONFIRMED, BookingEvent.of(BookingEvents.CONFIRMED, booking));
        }
        JsonNode json = new ObjectMapper().readTree(bytes);

        assertThat(json.get("bookingId").asText()).isEqualTo("00000000-0000-0000-0000-000000000001");
        assertThat(json.get("customerId").asText()).isEqualTo("cust-000001");
        assertThat(json.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(json.get("totalAmount").decimalValue()).isEqualByComparingTo("812.40");
        assertThat(json.get("currency").asText()).isEqualTo("GBP");
        assertThat(json.hasNonNull("eventId")).isTrue();
        assertThat(json.hasNonNull("occurredAt")).isTrue();
        JsonNode flight = json.get("items").get(0);
        assertThat(flight.get("type").asText()).isEqualTo("FLIGHT");
        assertThat(flight.get("itemId").asText()).isEqualTo("FL00001");
        assertThat(flight.get("startDate").asText()).isEqualTo("2027-03-12");
        assertThat(flight.get("endDate").isNull()).isTrue();
        assertThat(flight.get("holdId").asText()).isEqualTo("h-1");
        assertThat(json.get("items").get(1).get("endDate").asText()).isEqualTo("2027-03-19");
    }
}
