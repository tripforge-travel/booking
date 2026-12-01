package travel.tripforge.booking.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import travel.tripforge.booking.service.BookingService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PaymentRefundedListenerTest {

    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private final BookingService service = mock(BookingService.class);
    private final PaymentRefundedListener listener = new PaymentRefundedListener(json, service);

    @Test
    void passesTheRefundToTheService() {
        listener.onMessage("""
                {"refundId":"rf-1","chargeId":"ch-1","bookingId":"b-1","amount":12.5,"currency":"GBP",
                 "reason":"chargeback","refundedAt":"2026-12-01T10:00:00Z","somethingNew":true}""");

        verify(service).paymentRefunded(argThat(e -> e.refundId().equals("rf-1") && e.bookingId().equals("b-1")));
    }

    @Test
    void skipsUnreadableMessages() {
        listener.onMessage("not json");

        verify(service, never()).paymentRefunded(any());
    }
}
