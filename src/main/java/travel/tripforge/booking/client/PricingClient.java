package travel.tripforge.booking.client;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import travel.tripforge.booking.config.ClientsProperties;

import java.math.BigDecimal;
import java.util.List;

/** The final price of the booking's items, from pricing's {@code POST /quotes}. */
@Component
public class PricingClient {

    /**
     * @param fare  base fare per unit in {@code currency}, as the inventory service gives it
     * @param units seats (flight), room-nights (hotel) or car-days (car)
     */
    public record QuoteItem(String type, String itemId, BigDecimal fare, String currency, int units) {
    }

    public record QuoteRequest(String customerId, String currency, List<QuoteItem> items) {
    }

    public record QuoteResponse(String id, BigDecimal total, String currency) {
    }

    private final RestClient client;

    public PricingClient(RestClient.Builder builder, ClientsProperties props) {
        this.client = builder.clone().baseUrl(props.pricing()).build();
    }

    public QuoteResponse quote(QuoteRequest request) {
        return client.post()
                .uri("/quotes")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(QuoteResponse.class);
    }
}
