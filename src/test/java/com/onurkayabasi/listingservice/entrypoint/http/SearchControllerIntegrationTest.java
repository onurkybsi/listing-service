package com.onurkayabasi.listingservice.entrypoint.http;

import static com.jayway.jsonpath.JsonPath.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingSearchProjection;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.usecase.SearchListings;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SearchController.class)
final class SearchControllerIntegrationTest {
  private static final UUID LISTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

  @MockitoBean private SearchListings searchListings;
  @Autowired private MockMvc underTest;

  @Nested
  class Autocomplete {
    @ParameterizedTest
    @CsvSource({"autocomplete,10,AUTOCOMPLETE"})
    void should_ReturnOk_When_DefaultLimitIsUsed(
        String endpoint, int limit, SearchListings.Type type) throws Exception {
      // given
      var listings = List.of(ListingSearchProjection.from(listing()));
      when(searchListings.execute(any())).thenReturn(new SearchListings.Result(listings));

      // when
      var actual =
          underTest.perform(get("/listings/" + endpoint).param("query", "  Bike  ")).andReturn();

      // then
      var expected = new SearchListings.Command("Bike", limit, type);
      assertThat(actual.getResponse().getStatus()).isEqualTo(200);
      var expectedBody =
          parse(
                  """
                  [
                    {
                      "id": "00000000-0000-0000-0000-000000000001",
                      "title": "Bike",
                      "description": "Used once",
                      "price": 12345,
                      "currency": "EUR",
                      "status": "AVAILABLE"
                    }
                  ]
                  """)
              .read("$", Object.class);
      assertThat(parse(actual.getResponse().getContentAsString()).read("$", Object.class))
          .isEqualTo(expectedBody);
      verify(searchListings).execute(expected);
    }

    @ParameterizedTest
    @CsvSource({"autocomplete,1,AUTOCOMPLETE", "autocomplete,10,AUTOCOMPLETE"})
    void should_ReturnOk_When_ExplicitLimitIsWithinBounds(
        String endpoint, int limit, SearchListings.Type type) throws Exception {
      // given
      when(searchListings.execute(any())).thenReturn(new SearchListings.Result(List.of()));

      // when
      var actual =
          underTest
              .perform(
                  get("/listings/" + endpoint)
                      .param("query", "x".repeat(200))
                      .param("limit", Integer.toString(limit)))
              .andReturn();

      // then
      var expected = new SearchListings.Command("x".repeat(200), limit, type);
      assertThat(actual.getResponse().getStatus()).isEqualTo(200);
      assertThat(actual.getResponse().getContentAsString()).isEqualTo("[]");
      verify(searchListings).execute(expected);
    }

    @ParameterizedTest
    @MethodSource(
        "com.onurkayabasi.listingservice.entrypoint.http.SearchControllerIntegrationTest#invalidAutocompleteRequests")
    void should_ReturnBadRequest_When_QueryOrLimitIsInvalid(
        String endpoint, @Nullable String query, String limit) throws Exception {
      // given
      var request = get("/listings/" + endpoint).param("limit", limit);
      if (query != null) {
        request.param("query", query);
      }

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(searchListings);
    }
  }

  @Nested
  class Search {
    @ParameterizedTest
    @CsvSource({"search,20,FUZZY"})
    void should_ReturnOk_When_DefaultLimitIsUsed(
        String endpoint, int limit, SearchListings.Type type) throws Exception {
      // given
      var listings = List.of(ListingSearchProjection.from(listing()));
      when(searchListings.execute(any())).thenReturn(new SearchListings.Result(listings));

      // when
      var actual =
          underTest.perform(get("/listings/" + endpoint).param("query", "  Bike  ")).andReturn();

      // then
      var expected = new SearchListings.Command("Bike", limit, type);
      assertThat(actual.getResponse().getStatus()).isEqualTo(200);
      var expectedBody =
          parse(
                  """
                  [
                    {
                      "id": "00000000-0000-0000-0000-000000000001",
                      "title": "Bike",
                      "description": "Used once",
                      "price": 12345,
                      "currency": "EUR",
                      "status": "AVAILABLE"
                    }
                  ]
                  """)
              .read("$", Object.class);
      assertThat(parse(actual.getResponse().getContentAsString()).read("$", Object.class))
          .isEqualTo(expectedBody);
      verify(searchListings).execute(expected);
    }

    @ParameterizedTest
    @CsvSource({"search,1,FUZZY", "search,100,FUZZY"})
    void should_ReturnOk_When_ExplicitLimitIsWithinBounds(
        String endpoint, int limit, SearchListings.Type type) throws Exception {
      // given
      when(searchListings.execute(any())).thenReturn(new SearchListings.Result(List.of()));

      // when
      var actual =
          underTest
              .perform(
                  get("/listings/" + endpoint)
                      .param("query", "x".repeat(200))
                      .param("limit", Integer.toString(limit)))
              .andReturn();

      // then
      var expected = new SearchListings.Command("x".repeat(200), limit, type);
      assertThat(actual.getResponse().getStatus()).isEqualTo(200);
      assertThat(actual.getResponse().getContentAsString()).isEqualTo("[]");
      verify(searchListings).execute(expected);
    }

    @ParameterizedTest
    @MethodSource(
        "com.onurkayabasi.listingservice.entrypoint.http.SearchControllerIntegrationTest#invalidSearchRequests")
    void should_ReturnBadRequest_When_QueryOrLimitIsInvalid(
        String endpoint, @Nullable String query, String limit) throws Exception {
      // given
      var request = get("/listings/" + endpoint).param("limit", limit);
      if (query != null) {
        request.param("query", query);
      }

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      assertThat(actual.getResponse().getStatus()).isEqualTo(400);
      verifyNoInteractions(searchListings);
    }
  }

  @SuppressWarnings("unused")
  private static Stream<Arguments> invalidAutocompleteRequests() {
    return invalidSearches("autocomplete", "11");
  }

  @SuppressWarnings("unused")
  private static Stream<Arguments> invalidSearchRequests() {
    return invalidSearches("search", "101");
  }

  private static Stream<Arguments> invalidSearches(String endpoint, String excessiveLimit) {
    return Stream.of(
        Arguments.of(endpoint, null, "1"), Arguments.of(endpoint, "", "1"),
        Arguments.of(endpoint, "  ", "1"), Arguments.of(endpoint, "x".repeat(201), "1"),
        Arguments.of(endpoint, "Bike", "0"), Arguments.of(endpoint, "Bike", "-1"),
        Arguments.of(endpoint, "Bike", excessiveLimit), Arguments.of(endpoint, "Bike", "invalid"));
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
