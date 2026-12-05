package com.onurkayabasi;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootTest
final class ListingServiceApplicationTest {

    @Test
    void should_StartApplication_When_ExternalServicesAreAbsent(
            @Autowired ConfigurableApplicationContext context) {
        // given
        // The application uses its default configuration without external service adapters.

        // when
        var actual = context.isActive();

        // then
        assertThat(actual).isTrue();
    }
}
