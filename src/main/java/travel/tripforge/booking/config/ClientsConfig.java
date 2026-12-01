package travel.tripforge.booking.config;

import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

@Configuration
public class ClientsConfig {

    /** Every outbound call sends and accepts JSON. */
    @Bean
    RestClientCustomizer jsonDefaults() {
        return builder -> builder
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
    }
}
