package com.onurkayabasi.listingservice.entrypoint.http;

import static com.jayway.jsonpath.JsonPath.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.onurkayabasi.listingservice.exception.ConflictException;
import com.onurkayabasi.listingservice.exception.ForbiddenException;
import com.onurkayabasi.listingservice.exception.NotFoundException;
import com.onurkayabasi.listingservice.exception.PermanentException;
import com.onurkayabasi.listingservice.exception.RetryableException;
import com.onurkayabasi.listingservice.exception.UnprocessableContentException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(GlobalExceptionHandlerIntegrationTest.TestController.class)
@Import(GlobalExceptionHandlerIntegrationTest.TestController.class)
final class GlobalExceptionHandlerIntegrationTest {
  @Autowired private MockMvc underTest;

  @Nested
  class NotFound {
    @Test
    void should_ReturnNotFound_When_NotFoundExceptionIsThrown() throws Exception {
      // given
      var request = get("/test/errors/not-found");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 404, "title": "Not Found", "detail": "Listing not found"}
          """;
      assertProblem(actual, 404, expected);
    }
  }

  @Nested
  class Forbidden {
    @Test
    void should_ReturnForbidden_When_ForbiddenExceptionIsThrown() throws Exception {
      // given
      var request = get("/test/errors/forbidden");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 403, "title": "Forbidden", "detail": "Only the seller can update listing"}
          """;
      assertProblem(actual, 403, expected);
    }
  }

  @Nested
  class Conflict {
    @Test
    void should_ReturnConflict_When_ConflictExceptionIsThrown() throws Exception {
      // given
      var request = get("/test/errors/conflict");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 409, "title": "Conflict", "detail": "Listing is not available"}
          """;
      assertProblem(actual, 409, expected);
    }
  }

  @Nested
  class Unprocessable {
    @Test
    void should_ReturnUnprocessableContent_When_UnprocessableContentExceptionIsThrown()
        throws Exception {
      // given
      var request = get("/test/errors/unprocessable");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 422, "title": "Unprocessable Content", "detail": "Unsupported content"}
          """;
      assertProblem(actual, 422, expected);
    }
  }

  @Nested
  class Retryable {
    @Test
    void should_ReturnServiceUnavailable_When_RetryableExceptionIsThrown() throws Exception {
      // given
      var request = get("/test/errors/retryable");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 503, "title": "Service Unavailable", "detail": "Service temporarily unavailable"}
          """;
      assertProblem(actual, 503, expected);
    }
  }

  @Nested
  class InvalidParameters {
    @Test
    void should_ReturnBadRequest_When_MethodParameterConstraintIsViolated() throws Exception {
      // given
      var request = get("/test/parameters").param("count", "0");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 400, "title": "Bad Request", "detail": "Invalid request parameters"}
          """;
      assertProblem(actual, 400, expected);
    }
  }

  @Nested
  class InvalidRequest {
    @ParameterizedTest
    @ValueSource(strings = {"", "{", "null"})
    void should_ReturnBadRequest_When_RequestBodyCannotBeRead(String body) throws Exception {
      // given
      var request = post("/test/body").contentType(MediaType.APPLICATION_JSON).content(body);

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 400, "title": "Bad Request", "detail": "Invalid HTTP request"}
          """;
      assertProblem(actual, 400, expected);
    }

    @Test
    void should_ReturnBadRequest_When_ArgumentTypeDoesNotMatch() throws Exception {
      // given
      var request = get("/test/identity").header("X-User-Id", "invalid");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 400, "title": "Bad Request", "detail": "Invalid HTTP request"}
          """;
      assertProblem(actual, 400, expected);
    }
  }

  @Nested
  class Unexpected {
    @Test
    void should_ReturnBadRequest_When_RequiredHeaderIsMissing() throws Exception {
      // given
      var request = get("/test/identity");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 400, "title": "Bad Request", "detail": "Invalid HTTP request"}
          """;
      assertProblem(actual, 400, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"value\":\" \"}"})
    void should_ReturnBadRequest_When_RequestBodyConstraintIsViolated(String body)
        throws Exception {
      // given
      var request = post("/test/body").contentType(MediaType.APPLICATION_JSON).content(body);

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 400, "title": "Bad Request", "detail": "Invalid HTTP request"}
          """;
      assertProblem(actual, 400, expected);
    }

    @Test
    void should_ReturnMethodNotAllowed_When_RequestMethodIsUnsupported() throws Exception {
      // given
      var request = get("/test/body");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 405, "title": "Method Not Allowed", "detail": "Invalid HTTP request"}
          """;
      assertProblem(actual, 405, expected);
      assertThat(actual.getResponse().getHeader("Allow")).contains("POST");
    }

    @Test
    void should_ReturnUnsupportedMediaType_When_RequestMediaTypeIsUnsupported() throws Exception {
      // given
      var request = post("/test/body").contentType(MediaType.TEXT_PLAIN).content("text");

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 415, "title": "Unsupported Media Type", "detail": "Invalid HTTP request"}
          """;
      assertProblem(actual, 415, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"permanent", "illegal-state", "illegal-argument"})
    void should_ReturnInternalServerError_When_ExceptionHasNoSpecificMapping(String failure)
        throws Exception {
      // given
      var request = get("/test/errors/" + failure);

      // when
      var actual = underTest.perform(request).andReturn();

      // then
      var expected =
          """
          {"status": 500, "title": "Internal Server Error", "detail": "Internal server error"}
          """;
      assertProblem(actual, 500, expected);
    }
  }

  private static void assertProblem(MvcResult actual, int status, String expected)
      throws Exception {
    assertThat(actual.getResponse().getStatus()).isEqualTo(status);
    assertThat(actual.getResponse().getContentType())
        .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    assertThat(parse(actual.getResponse().getContentAsString()).read("$", Object.class))
        .isEqualTo(parse(expected).read("$", Object.class));
  }

  /** Non-final so Spring can proxy the method-validation boundary. */
  @TestComponent
  @RestController
  @RequestMapping("/test")
  @Validated
  static class TestController {
    @GetMapping("/errors/{failure}")
    void fail(@PathVariable String failure) {
      throw switch (failure) {
        case "not-found" -> new NotFoundException("Listing not found");
        case "forbidden" -> new ForbiddenException("Only the seller can update listing");
        case "conflict" -> new ConflictException("Listing is not available");
        case "unprocessable" -> new UnprocessableContentException("Unsupported content");
        case "retryable" -> new RetryableException("secret backend failure");
        case "permanent" -> new PermanentException("secret backend failure");
        case "illegal-state" -> new IllegalStateException("secret backend failure");
        default -> new IllegalArgumentException("secret backend failure");
      };
    }

    @GetMapping("/parameters")
    void parameters(@RequestParam @Min(1) int count) {
      /* ignored */
    }

    @GetMapping("/identity")
    void identity(@RequestHeader("X-User-Id") UUID userId) {
      /* ignored */
    }

    @PostMapping("/body")
    void body(@Valid @RequestBody Request request) {
      /* ignored */
    }

    record Request(@NotBlank String value) {}
  }
}
