package travel.tripforge.booking.web;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import travel.tripforge.booking.domain.Booking;
import travel.tripforge.booking.domain.BookingItem;
import travel.tripforge.booking.domain.ItemType;
import travel.tripforge.booking.service.BookingService;
import travel.tripforge.booking.service.ConflictException;
import travel.tripforge.booking.service.NotFoundException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookingController.class)
class BookingControllerTest {

    private static final String BODY = """
            {"customerId":"cust-1","currency":"GBP",
             "items":[{"type":"flight","itemId":"FL00001","startDate":"2027-03-12"},
                      {"type":"HOTEL","itemId":"HT00001","quantity":2,"startDate":"2027-03-12","endDate":"2027-03-19"}],
             "payment":{"cardToken":"tok_visa"}}""";

    @Autowired
    MockMvc mvc;

    @MockBean
    BookingService service;

    private static Booking booking(boolean confirmed) {
        Booking b = Booking.pending("cust-1", "GBP", List.of(new BookingItem(ItemType.FLIGHT, "FL00001", 1, LocalDate.of(2027, 3, 12), null)));
        ReflectionTestUtils.setField(b, "id", UUID.randomUUID());
        if (confirmed) {
            b.confirm();
        } else {
            b.cancel("fraud declined (score 95)");
        }
        return b;
    }

    @Test
    void confirmedBookingIs201() throws Exception {
        when(service.create(any())).thenReturn(new BookingService.Result(booking(true), BookingService.Outcome.CONFIRMED));

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.items[0].type").value("FLIGHT"))
                .andExpect(jsonPath("$.items[0].startDate").value("2027-03-12"));
    }

    @Test
    void passesEachItemsDatesToTheService() throws Exception {
        when(service.create(any())).thenReturn(new BookingService.Result(booking(true), BookingService.Outcome.CONFIRMED));

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());

        ArgumentCaptor<BookingService.NewBooking> sent = ArgumentCaptor.forClass(BookingService.NewBooking.class);
        verify(service).create(sent.capture());
        BookingItem hotel = sent.getValue().items().get(1);
        assertThat(hotel.getStartDate()).isEqualTo(LocalDate.of(2027, 3, 12));
        assertThat(hotel.getEndDate()).isEqualTo(LocalDate.of(2027, 3, 19));
        assertThat(hotel.getQuantity()).isEqualTo(2);
        assertThat(sent.getValue().items().get(0).getEndDate()).isNull();
    }

    @Test
    void hotelWithoutCheckOutIs400() throws Exception {
        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("""
                        {"customerId":"cust-1","currency":"GBP",
                         "items":[{"type":"HOTEL","itemId":"HT00001","startDate":"2027-03-12"}],
                         "payment":{"cardToken":"tok_visa"}}"""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void declinedBookingIs422WithTheReason() throws Exception {
        when(service.create(any())).thenReturn(new BookingService.Result(booking(false), BookingService.Outcome.DECLINED));

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.reason").value("fraud declined (score 95)"));
    }

    @Test
    void failedBookingIs502() throws Exception {
        when(service.create(any())).thenReturn(new BookingService.Result(booking(false), BookingService.Outcome.FAILED));

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadGateway());
    }

    @Test
    void invalidRequestIs400() throws Exception {
        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":\"cust-1\",\"currency\":\"gbp\",\"items\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownBookingIs404() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.get(id)).thenThrow(new NotFoundException("booking " + id + " not found"));

        mvc.perform(get("/bookings/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void cancellingANonConfirmedBookingIs409() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.cancel(id)).thenThrow(new ConflictException("not confirmed"));

        mvc.perform(post("/bookings/{id}/cancel", id)).andExpect(status().isConflict());
    }
}
