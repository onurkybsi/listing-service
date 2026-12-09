package com.onurkayabasi.listingservice.entrypoint.http;

import static com.jayway.jsonpath.JsonPath.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.usecase.CreateListing;
import com.onurkayabasi.listingservice.usecase.ReadListing;
import com.onurkayabasi.listingservice.usecase.UpdateListing;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ListingController.class)
final class ListingControllerIntegrationTest {
  private static final UUID BUYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final String VALID_BODY =
      """
      {"title":"Bike","description":"Used once","price":12345,"currency":"EUR"}
      """;

  @MockitoBean private CreateListing createListing;
  @MockitoBean private ReadListing readListing;
  @Autowired private MockMvc underTest;
  @MockitoBean private UpdateListing updateListing;

  @Nested
  class Create {
    @Test
    void should_ReturnCreated_When_ListingIsCreated() throws Exception {
      // given
      var listing = listing();
      when(createListing.execute(any())).thenReturn(new CreateListing.Result(listing));

      // when
      var actual =
          underTest
              .perform(
                  post("/listings")
                      .header("X-User-Id", SELLER_ID)
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(VALID_BODY))
              .andReturn();

      // then
      var expected =
          new CreateListing.Command(
              SELLER_ID, "Bike", "Used once", 12345, Currency.getInstance("EUR"));
      assertThat(actual.getResponse().getStatus()).isEqualTo(201);
      assertThat(actual.getResponse().getHeader("Location")).isEqualTo("/listings/" + LISTING_ID);
      var expectedBody =
          parse(
                  """
                  {
                    "id": "00000000-0000-0000-0000-000000000001",
                    "sellerId": "00000000-0000-0000-0000-000000000002",
                    "createdAt": "2026-12-08T10:00:00Z",
                    "version": 1,
                    "title": "Bike",
                    "description": "Used once",
                    "price": 12345,
                    "currency": "EUR",
                    "status": "AVAILABLE",
                    "updatedAt": "2026-12-08T10:00:00Z"
                  }
                  """)
              .read("$", Object.class);
      assertThat(parse(actual.getResponse().getContentAsString()).read("$", Object.class))
          .isEqualTo(expectedBody);
      verify(createListing).execute(expected);
    }

    @Test
    void should_ReturnCreated_When_EditableFieldsAreAtTheirBounds() throws Exception {
      // given
      var body =
          VALID_BODY
              .replace("Bike", "x".repeat(200))
              .replace("Used once", "x".repeat(10000))
              .replace("12345", "0");
      when(createListing.execute(any())).thenReturn(new CreateListing.Result(listing()));

      // when
      var actual =
          underTest
              .perform(
                  post("/listings")
                      .header("X-User-Id", SELLER_ID)
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(body))
              .andReturn();

      // then
      var expected =
          new CreateListing.Command(
              SELLER_ID, "x".repeat(200), "x".repeat(10000), 0, Currency.getInstance("EUR"));
      assertThat(actual.getResponse().getStatus()).isEqualTo(201);
      verify(createListing).execute(expected);
    }

    @ParameterizedTest
    @MethodSource(
        "com.onurkayabasi.listingservice.entrypoint.http.ListingControllerIntegrationTest#invalidBodies")
    void should_ReturnBadRequest_When_BodyIsInvalid(String body) throws Exception {
      // given
      // Invalid JSON, absent fields and invalid constrained values must stop at the HTTP boundary.

      // when
      var actual =
          underTest
              .perform(
                  post("/listings")
                      .header("X-User-Id", SELLER_ID)
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(body))
              .andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(createListing);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "invalid")
    void should_ReturnBadRequest_When_RequiredIdentityIsMissingOrMalformed(
        @Nullable String identity) throws Exception {
      // given
      var request = post("/listings").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY);
      if (identity != null) {
        request.header("X-User-Id", identity);
      }

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(createListing);
    }
  }

  @Nested
  class Read {
    @Test
    void should_ReturnOk_When_ListingExistsWithoutIdentityHeader() throws Exception {
      // given
      var listing = listing();
      when(readListing.execute(any())).thenReturn(new ReadListing.Result(listing));

      // when
      var actual = underTest.perform(get("/listings/{id}", LISTING_ID)).andReturn();

      // then
      var expected = new ReadListing.Command(LISTING_ID);
      assertThat(actual.getResponse().getStatus()).isEqualTo(200);
      var expectedBody =
          parse(
                  """
                  {
                    "id": "00000000-0000-0000-0000-000000000001",
                    "sellerId": "00000000-0000-0000-0000-000000000002",
                    "createdAt": "2026-12-08T10:00:00Z",
                    "version": 1,
                    "title": "Bike",
                    "description": "Used once",
                    "price": 12345,
                    "currency": "EUR",
                    "status": "AVAILABLE",
                    "updatedAt": "2026-12-08T10:00:00Z"
                  }
                  """)
              .read("$", Object.class);
      assertThat(parse(actual.getResponse().getContentAsString()).read("$", Object.class))
          .isEqualTo(expectedBody);
      verify(readListing).execute(expected);
    }

    @Test
    void should_ReturnBadRequest_When_ListingIdIsMalformed() throws Exception {
      // given
      var id = "invalid";

      // when
      var actual = underTest.perform(get("/listings/{id}", id)).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(readListing);
    }
  }

  @Nested
  class Update {
    @Test
    void should_ReturnOk_When_ListingIsUpdated() throws Exception {
      // given
      var listing = listing();
      when(updateListing.execute(any())).thenReturn(new UpdateListing.Result(listing));

      // when
      var actual =
          underTest
              .perform(
                  put("/listings/{id}", LISTING_ID)
                      .header("X-User-Id", SELLER_ID)
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(VALID_BODY))
              .andReturn();

      // then
      var expected =
          new UpdateListing.Command(
              LISTING_ID, SELLER_ID, "Bike", "Used once", 12345, Currency.getInstance("EUR"));
      assertThat(actual.getResponse().getStatus()).isEqualTo(200);
      var expectedBody =
          parse(
                  """
                  {
                    "id": "00000000-0000-0000-0000-000000000001",
                    "sellerId": "00000000-0000-0000-0000-000000000002",
                    "createdAt": "2026-12-08T10:00:00Z",
                    "version": 1,
                    "title": "Bike",
                    "description": "Used once",
                    "price": 12345,
                    "currency": "EUR",
                    "status": "AVAILABLE",
                    "updatedAt": "2026-12-08T10:00:00Z"
                  }
                  """)
              .read("$", Object.class);
      assertThat(parse(actual.getResponse().getContentAsString()).read("$", Object.class))
          .isEqualTo(expectedBody);
      verify(updateListing).execute(expected);
    }

    @ParameterizedTest
    @MethodSource(
        "com.onurkayabasi.listingservice.entrypoint.http.ListingControllerIntegrationTest#invalidBodies")
    void should_ReturnBadRequest_When_BodyIsInvalid(String body) throws Exception {
      // given
      // Update uses the same validated editable fields as creation.

      // when
      var actual =
          underTest
              .perform(
                  put("/listings/{id}", LISTING_ID)
                      .header("X-User-Id", SELLER_ID)
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(body))
              .andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(updateListing);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "invalid")
    void should_ReturnBadRequest_When_RequiredIdentityIsMissingOrMalformed(
        @Nullable String identity) throws Exception {
      // given
      var request =
          put("/listings/00000000-0000-0000-0000-000000000001")
              .contentType(MediaType.APPLICATION_JSON)
              .content(VALID_BODY);
      if (identity != null) {
        request.header("X-User-Id", identity);
      }

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(updateListing);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/listings/invalid"})
    void should_ReturnBadRequest_When_PathContainsInvalidId(String path) throws Exception {
      // given
      var request =
          put(path)
              .header("X-User-Id", BUYER_ID)
              .contentType(MediaType.APPLICATION_JSON)
              .content(VALID_BODY);

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(updateListing);
    }
  }

  @SuppressWarnings("unused")
  private static Stream<String> invalidBodies() {
    return Stream.of(
        "",
        "{",
        "{}",
        "null",
        VALID_BODY.replace("\"Bike\"", "\" \""),
        VALID_BODY.replace("\"Bike\"", "\"" + "x".repeat(201) + "\""),
        VALID_BODY.replace("\"Used once\"", "null"),
        VALID_BODY.replace("\"Used once\"", "\" \""),
        VALID_BODY.replace("\"Used once\"", "\"" + "x".repeat(10001) + "\""),
        VALID_BODY.replace("12345", "null"),
        VALID_BODY.replace("12345", "-1"),
        VALID_BODY.replace("12345", "1.5"),
        VALID_BODY.replace("12345", "9223372036854775808"),
        VALID_BODY.replace("\"EUR\"", "null"),
        VALID_BODY.replace("\"EUR\"", "\"INVALID\""));
  }

  private static Listing listing() {
    var now = OffsetDateTime.parse("2026-12-08T10:00:00Z");
    return new Listing(
        LISTING_ID,
        now,
        now,
        SELLER_ID,
        "Bike",
        "Used once",
        12345,
        Currency.getInstance("EUR"),
        ListingStatus.AVAILABLE,
        1);
  }
}
