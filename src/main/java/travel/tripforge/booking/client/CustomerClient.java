package travel.tripforge.booking.client;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import travel.tripforge.booking.config.ClientsProperties;

import java.util.List;

/** The customer's saved travellers, from customer's {@code GET /customers/{id}/travellers}. */
@Component
public class CustomerClient {

    public record TravellerResponse(String id, String firstName, String lastName) {
    }

    private static final ParameterizedTypeReference<List<TravellerResponse>> TRAVELLERS =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient client;

    public CustomerClient(RestClient.Builder builder, ClientsProperties props) {
        this.client = builder.clone().baseUrl(props.customer()).build();
    }

    public List<TravellerResponse> travellers(String customerId) {
        List<TravellerResponse> travellers = client.get()
                .uri("/customers/{id}/travellers", customerId)
                .retrieve()
                .body(TRAVELLERS);
        return travellers == null ? List.of() : travellers;
    }
}
