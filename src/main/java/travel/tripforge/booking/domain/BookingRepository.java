package travel.tripforge.booking.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    Optional<Booking> findByChargeId(String chargeId);

    Optional<Booking> findByIdempotencyKey(String idempotencyKey);
}
