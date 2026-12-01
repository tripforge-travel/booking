package travel.tripforge.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class Traveller {

    @Column(name = "traveller_id")
    private String travellerId;

    @Column(name = "first_name")
    private String firstName;

    @Column(name = "last_name")
    private String lastName;

    protected Traveller() {
    }

    public Traveller(String travellerId, String firstName, String lastName) {
        this.travellerId = travellerId;
        this.firstName = firstName;
        this.lastName = lastName;
    }

    public String getTravellerId() {
        return travellerId;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }
}
