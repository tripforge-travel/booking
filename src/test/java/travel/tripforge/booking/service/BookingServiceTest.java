package travel.tripforge.booking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import travel.tripforge.booking.client.CustomerClient;
import travel.tripforge.booking.client.FraudClient;
import travel.tripforge.booking.client.InventoryClient;
import travel.tripforge.booking.client.PaymentsClient;
import travel.tripforge.booking.client.PricingClient;
import travel.tripforge.booking.domain.Booking;
import travel.tripforge.booking.domain.BookingItem;
import travel.tripforge.booking.domain.BookingRepository;
import travel.tripforge.booking.domain.BookingStatus;
import travel.tripforge.booking.domain.HoldStatus;
import travel.tripforge.booking.domain.ItemType;
import travel.tripforge.booking.events.BookingEvents;
import travel.tripforge.booking.events.PaymentRefundedEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingServiceTest {

    private final BookingRepository repository = mock(BookingRepository.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private final PricingClient pricing = mock(PricingClient.class);
    private final CustomerClient customers = mock(CustomerClient.class);
    private final FraudClient fraud = mock(FraudClient.class);
    private final PaymentsClient payments = mock(PaymentsClient.class);
    private final BookingEvents events = mock(BookingEvents.class);
    private final BookingService service =
            new BookingService(repository, inventory, pricing, customers, fraud, payments, events);

    private static final LocalDate MAR_12 = LocalDate.of(2027, 3, 12);
    private static final LocalDate MAR_19 = LocalDate.of(2027, 3, 19);

    @BeforeEach
    void setUp() {
        when(repository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            if (b.getId() == null) {
                ReflectionTestUtils.setField(b, "id", UUID.randomUUID());
            }
            return b;
        });
        when(inventory.hold(any(), argThat(i -> i != null && i.getType() == ItemType.FLIGHT))).thenReturn(new InventoryClient.HoldResponse("h-fl", "HELD"));
        when(inventory.hold(any(), argThat(i -> i != null && i.getType() == ItemType.HOTEL))).thenReturn(new InventoryClient.HoldResponse("h-ht", "HELD"));
        when(inventory.hold(any(), argThat(i -> i != null && i.getType() == ItemType.CAR))).thenReturn(new InventoryClient.HoldResponse("h-cr", "HELD"));
        when(inventory.item(ItemType.FLIGHT, "FL00001")).thenReturn(new InventoryClient.ItemResponse("FL00001", new BigDecimal("400.00"), "GBP"));
        when(inventory.item(ItemType.HOTEL, "HT00001")).thenReturn(new InventoryClient.ItemResponse("HT00001", new BigDecimal("150.00"), "USD"));
        when(inventory.item(ItemType.CAR, "CR00001")).thenReturn(new InventoryClient.ItemResponse("CR00001", new BigDecimal("40.00"), "USD"));
        when(pricing.quote(any())).thenReturn(new PricingClient.QuoteResponse("q-1", new BigDecimal("1234.50"), "GBP"));
        when(customers.travellers("cust-1")).thenReturn(List.of(new CustomerClient.TravellerResponse("t-1", "Ada", "Lovelace")));
        when(fraud.score(any())).thenReturn(new FraudClient.ScoreResponse("s-1", 10, "APPROVE"));
        when(payments.charge(any())).thenReturn(new PaymentsClient.ChargeResponse("ch-1", "APPROVED", null));
        when(payments.refund(any())).thenReturn(new PaymentsClient.RefundResponse("rf-1", "ch-1", "SUCCEEDED"));
    }

    private BookingService.Result book() {
        return service.create(new BookingService.NewBooking("cust-1", "GBP", List.of(
                new BookingItem(ItemType.FLIGHT, "FL00001", 2, MAR_12, null),
                new BookingItem(ItemType.HOTEL, "HT00001", 1, MAR_12, MAR_19),
                new BookingItem(ItemType.CAR, "CR00001", 1, MAR_12, MAR_19)), "tok_visa"));
    }

    @Test
    void confirmsWhenEveryStepSucceeds() {
        BookingService.Result result = book();

        assertThat(result.outcome()).isEqualTo(BookingService.Outcome.CONFIRMED);
        Booking b = result.booking();
        assertThat(b.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(b.getTotalAmount()).isEqualByComparingTo("1234.50");
        assertThat(b.getChargeId()).isEqualTo("ch-1");
        assertThat(b.getFraudScore()).isEqualTo(10);
        assertThat(b.getTravellers()).hasSize(1);
        assertThat(b.getItems()).allMatch(i -> i.getHoldStatus() == HoldStatus.CONFIRMED);
        verify(inventory).confirm(ItemType.FLIGHT, "h-fl");
        verify(inventory).confirm(ItemType.HOTEL, "h-ht");
        verify(inventory).confirm(ItemType.CAR, "h-cr");
        verify(events).confirmed(b);
        verify(events, never()).cancelled(any());
    }

    @Test
    void aRepeatedIdempotencyKeyGetsTheEarlierBookingWithoutACheckout() {
        Booking earlier = book().booking();
        when(repository.findByIdempotencyKey("k-1")).thenReturn(Optional.of(earlier));

        BookingService.Result again = service.create(new BookingService.NewBooking("cust-1", "GBP",
                List.of(new BookingItem(ItemType.FLIGHT, "FL00001", 2, MAR_12, null)), "tok_visa", "k-1"));

        assertThat(again.outcome()).isEqualTo(BookingService.Outcome.CONFIRMED);
        assertThat(again.booking()).isSameAs(earlier);
        verify(payments).charge(any());
    }

    @Test
    void holdsEachItemForItsDatesAndPricesItsUnitsAtTheInventoryFare() {
        book();

        ArgumentCaptor<BookingItem> held = ArgumentCaptor.forClass(BookingItem.class);
        verify(inventory, org.mockito.Mockito.times(3)).hold(any(), held.capture());
        assertThat(held.getAllValues()).extracting(BookingItem::getStartDate).containsOnly(MAR_12);
        ArgumentCaptor<PricingClient.QuoteRequest> quote = ArgumentCaptor.forClass(PricingClient.QuoteRequest.class);
        verify(pricing).quote(quote.capture());
        assertThat(quote.getValue().currency()).isEqualTo("GBP");
        assertThat(quote.getValue().items()).containsExactly(
                new PricingClient.QuoteItem("FLIGHT", "FL00001", new BigDecimal("400.00"), "GBP", 2),
                new PricingClient.QuoteItem("HOTEL", "HT00001", new BigDecimal("150.00"), "USD", 7),
                new PricingClient.QuoteItem("CAR", "CR00001", new BigDecimal("40.00"), "USD", 7));
    }

    @Test
    void fraudDeclineReleasesHoldsWithoutCharging() {
        when(fraud.score(any())).thenReturn(new FraudClient.ScoreResponse("s-1", 95, "DECLINE"));

        BookingService.Result result = book();

        assertThat(result.outcome()).isEqualTo(BookingService.Outcome.DECLINED);
        assertThat(result.booking().getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(result.booking().getFailureReason()).contains("fraud");
        verify(payments, never()).charge(any());
        verify(inventory).release(ItemType.FLIGHT, "h-fl");
        verify(inventory).release(ItemType.HOTEL, "h-ht");
        verify(inventory).release(ItemType.CAR, "h-cr");
        verify(events).cancelled(result.booking());
    }

    @Test
    void cardDeclineReleasesHoldsAndNeedsNoRefund() {
        when(payments.charge(any())).thenReturn(new PaymentsClient.ChargeResponse("ch-1", "DECLINED", "insufficient_funds"));

        BookingService.Result result = book();

        assertThat(result.outcome()).isEqualTo(BookingService.Outcome.DECLINED);
        assertThat(result.booking().getFailureReason()).contains("insufficient_funds");
        verify(payments, never()).refund(any());
        verify(inventory).release(ItemType.CAR, "h-cr");
    }

    @Test
    void unavailableItemReleasesOnlyTheHoldsPlaced() {
        when(inventory.hold(any(), argThat(i -> i != null && i.getType() == ItemType.HOTEL)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.CONFLICT, "Conflict", null, null, null));

        BookingService.Result result = book();

        assertThat(result.outcome()).isEqualTo(BookingService.Outcome.DECLINED);
        verify(inventory).release(ItemType.FLIGHT, "h-fl");
        verify(inventory, never()).release(eq(ItemType.HOTEL), any());
        verify(inventory, never()).hold(any(), argThat(i -> i != null && i.getType() == ItemType.CAR));
        verify(pricing, never()).quote(any());
    }

    @Test
    void failureAfterTheChargeRefundsIt() {
        org.mockito.Mockito.doThrow(new ResourceAccessException("read timed out"))
                .when(inventory).confirm(ItemType.HOTEL, "h-ht");

        BookingService.Result result = book();

        assertThat(result.outcome()).isEqualTo(BookingService.Outcome.FAILED);
        assertThat(result.booking().getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(result.booking().getRefundId()).isEqualTo("rf-1");
        verify(payments).refund(new PaymentsClient.RefundRequest("ch-1", new BigDecimal("1234.50"),
                "booking failed: failed: ResourceAccessException: read timed out"));
        verify(inventory).release(ItemType.FLIGHT, "h-fl");
        verify(inventory).release(ItemType.HOTEL, "h-ht");
        verify(inventory).release(ItemType.CAR, "h-cr");
    }

    @Test
    void customerCancellationRefundsAndPublishes() {
        Booking confirmed = book().booking();
        when(repository.findById(confirmed.getId())).thenReturn(Optional.of(confirmed));

        Booking cancelled = service.cancel(confirmed.getId());

        assertThat(cancelled.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.getRefundId()).isEqualTo("rf-1");
        verify(events).cancelled(cancelled);
    }

    @Test
    void cancellationKeepsTheBookingWhenTheRefundFails() {
        Booking confirmed = book().booking();
        when(repository.findById(confirmed.getId())).thenReturn(Optional.of(confirmed));
        when(payments.refund(any())).thenThrow(new ResourceAccessException("connection refused"));

        assertThatThrownBy(() -> service.cancel(confirmed.getId())).isInstanceOf(DownstreamException.class);
        assertThat(confirmed.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void onlyAConfirmedBookingCanBeCancelled() {
        Booking pending = Booking.pending("cust-1", "GBP", List.of());
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.cancel(id)).isInstanceOf(ConflictException.class);
    }

    @Test
    void externalRefundCancelsAConfirmedBooking() {
        Booking confirmed = book().booking();
        when(repository.findById(confirmed.getId())).thenReturn(Optional.of(confirmed));

        service.paymentRefunded(new PaymentRefundedEvent("e-1", "rf-9", "ch-1", confirmed.getId().toString(),
                new BigDecimal("1234.50"), "GBP", "chargeback", Instant.now()));

        assertThat(confirmed.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(confirmed.getRefundId()).isEqualTo("rf-9");
        verify(events).cancelled(confirmed);
    }

    @Test
    void refundOfAnAlreadyCancelledBookingDoesNotPublishAgain() {
        when(fraud.score(any())).thenReturn(new FraudClient.ScoreResponse("s-1", 95, "DECLINE"));
        Booking cancelled = book().booking();
        when(repository.findById(cancelled.getId())).thenReturn(Optional.of(cancelled));

        service.paymentRefunded(new PaymentRefundedEvent("e-1", "rf-9", "ch-1", cancelled.getId().toString(),
                BigDecimal.TEN, "GBP", "booking failed", Instant.now()));

        verify(events, org.mockito.Mockito.times(1)).cancelled(cancelled);
        assertThat(cancelled.getRefundId()).isEqualTo("rf-9");
    }
}
