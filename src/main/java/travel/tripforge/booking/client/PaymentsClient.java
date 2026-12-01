package travel.tripforge.booking.client;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import travel.tripforge.booking.config.ClientsProperties;

import java.math.BigDecimal;

/** Charges and refunds, through payments' {@code POST /charges} and {@code POST /refunds}. */
@Component
public class PaymentsClient {

    public record ChargeRequest(String bookingId, String customerId, BigDecimal amount, String currency,
                                String cardToken) {
    }

    public record ChargeResponse(String id, String status, String declineCode) {
        public boolean approved() {
            return "APPROVED".equalsIgnoreCase(status);
        }
    }

    public record RefundRequest(String chargeId, BigDecimal amount, String reason) {
    }

    public record RefundResponse(String id, String chargeId, String status) {
    }

    private final RestClient client;

    public PaymentsClient(RestClient.Builder builder, ClientsProperties props) {
        this.client = builder.clone().baseUrl(props.payments()).build();
    }

    public ChargeResponse charge(ChargeRequest request) {
        return client.post()
                .uri("/charges")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(ChargeResponse.class);
    }

    public RefundResponse refund(RefundRequest request) {
        return client.post()
                .uri("/refunds")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(RefundResponse.class);
    }
}
