package travel.tripforge.booking.domain;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the Flyway migrations on H2 and round-trips a booking with its items and travellers. */
@DataJpaTest
class BookingRepositoryTest {

    @Autowired
    BookingRepository repository;

    @Autowired
    TestEntityManager em;

    @Test
    void storesABookingWithItemsAndTravellers() {
        Booking booking = Booking.pending("cust-1", "GBP", List.of(
                new BookingItem(ItemType.FLIGHT, "FL-1", 1, LocalDate.of(2027, 3, 12), null),
                new BookingItem(ItemType.CAR, "CR-7", 1, LocalDate.of(2027, 3, 12), LocalDate.of(2027, 3, 19))));
        booking.getItems().get(0).held("h-1");
        booking.priced("q-1", new BigDecimal("99.90"), "GBP");
        booking.travellers(List.of(new Traveller("t-1", "Ada", "Lovelace")));
        booking.charged("ch-1");
        booking.confirm();
        Booking saved = repository.saveAndFlush(booking);
        em.clear();

        Booking loaded = repository.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(loaded.getItems()).extracting(BookingItem::getItemId).containsExactly("FL-1", "CR-7");
        assertThat(loaded.getItems().get(0).getHoldId()).isEqualTo("h-1");
        assertThat(loaded.getItems().get(1).getEndDate()).isEqualTo(LocalDate.of(2027, 3, 19));
        assertThat(loaded.getTravellers()).extracting(Traveller::getLastName).containsExactly("Lovelace");
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(repository.findByChargeId("ch-1")).isPresent();
    }
}
