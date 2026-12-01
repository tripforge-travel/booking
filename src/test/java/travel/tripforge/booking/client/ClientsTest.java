package travel.tripforge.booking.client;

import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import travel.tripforge.booking.config.ClientsProperties;
import travel.tripforge.booking.domain.BookingItem;
import travel.tripforge.booking.domain.ItemType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ClientsTest {

    private static final LocalDate MAR_12 = LocalDate.of(2027, 3, 12);
    private static final LocalDate MAR_19 = LocalDate.of(2027, 3, 19);

    private final ClientsProperties props = new ClientsProperties("http://flights", "http://hotels", "http://cars",
            "http://pricing", "http://customer", "http://fraud", "http://payments");
    /** Like Spring Boot's auto-configured builder: dates are written as ISO strings, not arrays. */
    private final RestClient.Builder builder = RestClient.builder().messageConverters(converters -> {
        converters.removeIf(MappingJackson2HttpMessageConverter.class::isInstance);
        converters.add(new MappingJackson2HttpMessageConverter(Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build()));
    });
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    @Test
    void holdsGoToTheServiceForTheItemType() {
        InventoryClient client = new InventoryClient(builder, props);
        server.expect(requestTo("http://hotels/holds")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"bookingId":"b-1","itemId":"HT00001","checkIn":"2027-03-12","checkOut":"2027-03-19","rooms":2}""", true))
                .andRespond(withSuccess("{\"id\":\"h-9\",\"status\":\"HELD\",\"expiresAt\":\"2026-01-01T00:00:00Z\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://hotels/holds/h-9/confirm")).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess());
        server.expect(requestTo("http://cars/holds/h-3")).andExpect(method(HttpMethod.DELETE))
                .andRespond(withSuccess());

        assertThat(client.hold("b-1", new BookingItem(ItemType.HOTEL, "HT00001", 2, MAR_12, MAR_19)).id())
                .isEqualTo("h-9");
        client.confirm(ItemType.HOTEL, "h-9");
        client.release(ItemType.CAR, "h-3");
        server.verify();
    }

    @Test
    void eachInventoryServiceGetsItsOwnHoldShape() {
        InventoryClient client = new InventoryClient(builder, props);
        server.expect(requestTo("http://flights/holds")).andExpect(content().json("""
                        {"bookingId":"b-1","itemId":"FL00001","date":"2027-03-12","seats":3}""", true))
                .andRespond(withSuccess("{\"id\":\"h-1\",\"status\":\"HELD\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://cars/holds")).andExpect(content().json("""
                        {"bookingId":"b-1","itemId":"CR00001","pickupDate":"2027-03-12","dropoffDate":"2027-03-19","cars":1}""", true))
                .andRespond(withSuccess("{\"id\":\"h-2\",\"status\":\"HELD\"}", MediaType.APPLICATION_JSON));

        client.hold("b-1", new BookingItem(ItemType.FLIGHT, "FL00001", 3, MAR_12, null));
        client.hold("b-1", new BookingItem(ItemType.CAR, "CR00001", 1, MAR_12, MAR_19));
        server.verify();
    }

    @Test
    void itemReadsTheInventoryFare() {
        InventoryClient client = new InventoryClient(builder, props);
        server.expect(requestTo("http://flights/items/FL00001")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":"FL00001","flightNumber":"TF1001","origin":"LON","destination":"NYC",
                         "fare":412.50,"currency":"GBP","durationMinutes":480}""", MediaType.APPLICATION_JSON));

        InventoryClient.ItemResponse item = client.item(ItemType.FLIGHT, "FL00001");

        assertThat(item.fare()).isEqualByComparingTo("412.50");
        assertThat(item.currency()).isEqualTo("GBP");
    }

    @Test
    void quoteSendsWhatPricingNeeds() {
        PricingClient client = new PricingClient(builder, props);
        server.expect(requestTo("http://pricing/quotes")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"customerId":"cust-000001","currency":"GBP",
                         "items":[{"type":"HOTEL","itemId":"HT00001","fare":150.00,"currency":"USD","units":7}]}""", true))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("""
                        {"id":"5b1c3c1e-2d0c-4a43-9a43-0b8f3b0b1f10","customerId":"cust-000001","currency":"GBP",
                         "tier":"BLUE","lines":[],"total":958.11}"""));

        PricingClient.QuoteResponse quote = client.quote(new PricingClient.QuoteRequest("cust-000001", "GBP", List.of(
                new PricingClient.QuoteItem("HOTEL", "HT00001", new BigDecimal("150.00"), "USD", 7))));

        assertThat(quote.total()).isEqualByComparingTo("958.11");
        assertThat(quote.currency()).isEqualTo("GBP");
    }

    @Test
    void chargeReadsTheProviderOutcome() {
        PaymentsClient client = new PaymentsClient(builder, props);
        server.expect(requestTo("http://payments/charges")).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"id\":\"ch-1\",\"status\":\"DECLINED\",\"declineCode\":\"do_not_honor\"}",
                        MediaType.APPLICATION_JSON));

        PaymentsClient.ChargeResponse charge = client.charge(
                new PaymentsClient.ChargeRequest("b-1", "cust-1", BigDecimal.TEN, "GBP", "tok"));

        assertThat(charge.approved()).isFalse();
        assertThat(charge.declineCode()).isEqualTo("do_not_honor");
    }
}
