package travel.tripforge.booking.client;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import travel.tripforge.booking.config.ClientsProperties;

import java.math.BigDecimal;

/** A risk score for the payment, from fraud's {@code POST /scores}. */
@Component
public class FraudClient {

    public record ScoreRequest(String bookingId, String customerId, BigDecimal amount, String currency,
                               String cardToken, int itemCount) {
    }

    public record ScoreResponse(String id, int score, String decision) {
        public boolean declined() {
            return "DECLINE".equalsIgnoreCase(decision);
        }
    }

    private final RestClient client;

    public FraudClient(RestClient.Builder builder, ClientsProperties props) {
        this.client = builder.clone().baseUrl(props.fraud()).build();
    }

    public ScoreResponse score(ScoreRequest request) {
        return client.post()
                .uri("/scores")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(ScoreResponse.class);
    }
}
