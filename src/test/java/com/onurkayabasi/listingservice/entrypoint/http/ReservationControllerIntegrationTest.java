package com.onurkayabasi.listingservice.entrypoint.http;

import static com.jayway.jsonpath.JsonPath.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.usecase.CancelReservation;
import com.onurkayabasi.listingservice.usecase.ReserveListingV2;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReservationController.class)
final class ReservationControllerIntegrationTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID RESERVATION_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000004");

  @MockitoBean private CancelReservation cancelReservation;
  @MockitoBean private ReserveListingV2 reserveListing;
  @Autowired private MockMvc underTest;

  @Nested
  class Create {
    @Test
    void should_ReturnCreated_When_ListingIsReserved() throws Exception {
      // given
      var reservation = reservation(ReservationStatus.ACTIVE);
      when(reserveListing.execute(any())).thenReturn(new ReserveListingV2.Result(reservation));

      // when
      var actual =
          underTest
              .perform(
                  post("/listings/{id}/reservations", LISTING_ID).header("X-User-Id", BUYER_ID))
              .andReturn();

      // then
      var expected = new ReserveListingV2.Command(LISTING_ID, BUYER_ID);
      assertThat(actual.getResponse().getStatus()).isEqualTo(201);
      assertThat(actual.getResponse().getHeader("Location"))
          .isEqualTo("/listings/" + LISTING_ID + "/reservations/" + RESERVATION_ID);
      var expectedBody =
          parse(
                  """
                  {
                    "id": "00000000-0000-0000-0000-000000000004",
                    "createdAt": "2026-12-08T10:00:00Z",
                    "listingId": "00000000-0000-0000-0000-000000000001",
                    "buyerId": "00000000-0000-0000-0000-000000000003",
                    "status": "ACTIVE",
                    "reservedAt": "2026-12-08T10:00:00Z",
                    "expiresAt": "2026-12-08T10:15:00Z",
                    "updatedAt": "2026-12-08T10:00:00Z"
                  }
                  """)
              .read("$", Object.class);
      assertThat(parse(actual.getResponse().getContentAsString()).read("$", Object.class))
          .isEqualTo(expectedBody);
      verify(reserveListing).execute(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "invalid")
    void should_ReturnBadRequest_When_RequiredIdentityIsMissingOrMalformed(
        @Nullable String identity) throws Exception {
      // given
      var request =
          post("/listings/00000000-0000-0000-0000-000000000001/reservations")
              .contentType(MediaType.APPLICATION_JSON);
      if (identity != null) {
        request.header("X-User-Id", identity);
      }

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(reserveListing);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/listings/invalid/reservations"})
    void should_ReturnBadRequest_When_PathContainsInvalidId(String path) throws Exception {
      // given
      var request =
          post(path).header("X-User-Id", BUYER_ID).contentType(MediaType.APPLICATION_JSON);

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(reserveListing);
    }
  }

  @Nested
  class Cancel {
    @Test
    void should_ReturnOk_When_ReservationIsCancelled() throws Exception {
      // given
      var reservation = reservation(ReservationStatus.CANCELLED);
      when(cancelReservation.execute(any())).thenReturn(new CancelReservation.Result(reservation));

      // when
      var actual =
          underTest
              .perform(
                  delete("/listings/{id}/reservations/{reservationId}", LISTING_ID, RESERVATION_ID)
                      .header("X-User-Id", BUYER_ID))
              .andReturn();

      // then
      var expected = new CancelReservation.Command(RESERVATION_ID, LISTING_ID, BUYER_ID);
      assertThat(actual.getResponse().getStatus()).isEqualTo(200);
      var expectedBody =
          parse(
                  """
                  {
                    "id": "00000000-0000-0000-0000-000000000004",
                    "createdAt": "2026-12-08T10:00:00Z",
                    "listingId": "00000000-0000-0000-0000-000000000001",
                    "buyerId": "00000000-0000-0000-0000-000000000003",
                    "status": "CANCELLED",
                    "reservedAt": "2026-12-08T10:00:00Z",
                    "expiresAt": "2026-12-08T10:15:00Z",
                    "updatedAt": "2026-12-08T10:00:00Z"
                  }
                  """)
              .read("$", Object.class);
      assertThat(parse(actual.getResponse().getContentAsString()).read("$", Object.class))
          .isEqualTo(expectedBody);
      verify(cancelReservation).execute(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "invalid")
    void should_ReturnBadRequest_When_RequiredIdentityIsMissingOrMalformed(
        @Nullable String identity) throws Exception {
      // given
      var request =
          delete(
                  "/listings/00000000-0000-0000-0000-000000000001/reservations/00000000-0000-0000-0000-000000000004")
              .contentType(MediaType.APPLICATION_JSON);
      if (identity != null) {
        request.header("X-User-Id", identity);
      }

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(cancelReservation);
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
          "/listings/invalid/reservations/00000000-0000-0000-0000-000000000004",
          "/listings/00000000-0000-0000-0000-000000000001/reservations/invalid"
        })
    void should_ReturnBadRequest_When_PathContainsInvalidId(String path) throws Exception {
      // given
      var request =
          delete(path).header("X-User-Id", BUYER_ID).contentType(MediaType.APPLICATION_JSON);

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(cancelReservation);
    }
  }

  private static Reservation reservation(ReservationStatus status) {
    var now = OffsetDateTime.parse("2026-12-08T10:00:00Z");
    return new Reservation(
        RESERVATION_ID, now, now, LISTING_ID, BUYER_ID, now, now.plusSeconds(900), status);
  }
}
