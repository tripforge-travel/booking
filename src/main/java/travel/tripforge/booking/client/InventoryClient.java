package travel.tripforge.booking.client;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import travel.tripforge.booking.config.ClientsProperties;
import travel.tripforge.booking.domain.BookingItem;
import travel.tripforge.booking.domain.ItemType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;

/**
 * Holds on flights, hotels and cars: place, confirm, release; and an item's base fare
 * ({@code GET /items/{id}}), for the final price. The three services share the paths, but each names
 * the dates and quantity of a hold its own way (see the hold records below).
 */
@Component
public class InventoryClient {

    /** {@code POST /holds} on flights: seats on one day. */
    public record FlightHoldRequest(String bookingId, String itemId, LocalDate date, int seats) {
    }

    /** {@code POST /holds} on hotels: rooms for the nights {@code [checkIn, checkOut)}. */
    public record HotelHoldRequest(String bookingId, String itemId, LocalDate checkIn, LocalDate checkOut, int rooms) {
    }

    /** {@code POST /holds} on cars: cars for the days {@code [pickupDate, dropoffDate)}. */
    public record CarHoldRequest(String bookingId, String itemId, LocalDate pickupDate, LocalDate dropoffDate,
                                 int cars) {
    }

    public record HoldResponse(String id, String status) {
    }

    /** The parts of {@code GET /items/{id}} booking uses: the base fare per unit and its currency. */
    public record ItemResponse(String id, BigDecimal fare, String currency) {
    }

    private final Map<ItemType, RestClient> clients = new EnumMap<>(ItemType.class);

    public InventoryClient(RestClient.Builder builder, ClientsProperties props) {
        clients.put(ItemType.FLIGHT, builder.clone().baseUrl(props.flights()).build());
        clients.put(ItemType.HOTEL, builder.clone().baseUrl(props.hotels()).build());
        clients.put(ItemType.CAR, builder.clone().baseUrl(props.cars()).build());
    }

    public HoldResponse hold(String bookingId, BookingItem item) {
        return clients.get(item.getType()).post()
                .uri("/holds")
                .contentType(MediaType.APPLICATION_JSON)
                .body(holdRequest(bookingId, item))
                .retrieve()
                .body(HoldResponse.class);
    }

    static Object holdRequest(String bookingId, BookingItem item) {
        return switch (item.getType()) {
            case FLIGHT -> new FlightHoldRequest(bookingId, item.getItemId(), item.getStartDate(), item.getQuantity());
            case HOTEL -> new HotelHoldRequest(bookingId, item.getItemId(), item.getStartDate(), item.getEndDate(),
                    item.getQuantity());
            case CAR -> new CarHoldRequest(bookingId, item.getItemId(), item.getStartDate(), item.getEndDate(),
                    item.getQuantity());
        };
    }

    public ItemResponse item(ItemType type, String itemId) {
        return clients.get(type).get()
                .uri("/items/{id}", itemId)
                .retrieve()
                .body(ItemResponse.class);
    }

    public void confirm(ItemType type, String holdId) {
        clients.get(type).post()
                .uri("/holds/{id}/confirm", holdId)
                .retrieve()
                .toBodilessEntity();
    }

    public void release(ItemType type, String holdId) {
        clients.get(type).delete()
                .uri("/holds/{id}", holdId)
                .retrieve()
                .toBodilessEntity();
    }
}
