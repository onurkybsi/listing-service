package com.onurkayabasi.listingservice;

import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.atOnceUsers;
import static io.gatling.javaapi.core.CoreDsl.details;
import static io.gatling.javaapi.core.CoreDsl.dummy;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;
import static java.util.UUID.randomUUID;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@SuppressWarnings("java:S1192")
public final class ReservationContentionSimulation extends Simulation {
  private final AtomicReference<String> listingId = new AtomicReference<>("");
  private final AtomicInteger nextBuyer = new AtomicInteger();
  private final AtomicInteger winners = new AtomicInteger();

  public ReservationContentionSimulation() {
    var baseUrl = baseUrl("BASE_URL", "http://localhost:8080");
    var buyers = integer("BUYERS", 10);
    var rounds = integer("ROUNDS", 100);
    var warmupRounds = integer("WARMUP_ROUNDS", 3);
    var requestTimeout = Duration.ofSeconds(integer("REQUEST_TIMEOUT_SECONDS", 10));
    var maxDuration = Duration.ofSeconds(integer("MAX_DURATION_SECONDS", 600));
    setUp(competition(buyers, warmupRounds, rounds, requestTimeout).injectOpen(atOnceUsers(buyers)))
        .protocols(
            http.baseUrl(baseUrl)
                .acceptHeader("application/json")
                .contentTypeHeader("application/json")
                .disableFollowRedirect()
                .disableWarmUp())
        .maxDuration(maxDuration)
        .assertions(
            global().failedRequests().count().is(0L),
            details("reserve").allRequests().count().is((long) buyers * rounds),
            details("round correctness").allRequests().count().is((long) rounds));
  }

  /** Configures synchronized warm-up and measured rounds, checking for one winner in each round. */
  private ScenarioBuilder competition(
      int buyers, int warmupRounds, int rounds, Duration requestTimeout) {
    return scenario("Competing buyers")
        .exec(session -> session.set("buyerIndex", nextBuyer.getAndIncrement()))
        .repeat(warmupRounds + rounds, "round")
        .on(
            exec(session ->
                    session
                        .markAsSucceeded()
                        .remove("responseStatus")
                        .remove("listingId")
                        .set("buyerId", randomUUID().toString()))
                .doIf(session -> session.getInt("buyerIndex") == 0)
                .then(prepareListing(requestTimeout))
                .rendezVous(buyers)
                .exec(session -> session.set("listingId", listingId.get()))
                .doIf(session -> !session.getString("listingId").isEmpty())
                .then(reserveListing(warmupRounds, requestTimeout))
                .rendezVous(buyers)
                .doIf(session -> session.getInt("buyerIndex") == 0)
                .then(
                    dummy(
                            session ->
                                session.getInt("round") < warmupRounds
                                    ? "warmup correctness"
                                    : "round correctness",
                            0)
                        .withSuccess(session -> winners.get() == 1)));
  }

  /** Configures listing creation, shares its ID with the buyers, and resets the winner count. */
  private ChainBuilder prepareListing(Duration requestTimeout) {
    return exec(http("prepare listing")
            .post("/listings")
            .requestTimeout(requestTimeout)
            .header("X-User-Id", session -> randomUUID().toString())
            .body(
                StringBody(
                    """
                    {
                      "title":"Reservation load test",
                      "description":"Competing buyers",
                      "price":10000,
                      "currency":"EUR"
                    }
                    """))
            .check(
                status().is(201),
                jsonPath("$.status").is("AVAILABLE"),
                jsonPath("$.id").ofString().transform(UUID::fromString).exists(),
                jsonPath("$.id").saveAs("listingId")))
        .exec(session -> {
          listingId.set(session.isFailed() ? "" : session.getString("listingId"));
          winners.set(0);
          return session.markAsSucceeded();
        });
  }

  /** Configures reservation requests, checks their responses, and counts winners. */
  private ChainBuilder reserveListing(int warmupRounds, Duration requestTimeout) {
    return exec(http(
                session -> session.getInt("round") < warmupRounds ? "warmup reserve" : "reserve")
            .post("/listings/#{listingId}/reservations")
            .requestTimeout(requestTimeout)
            .header("X-User-Id", "#{buyerId}")
            .check(status().saveAs("responseStatus"), status().in(201, 409))
            .checkIf(session -> session.getInt("responseStatus") == 201)
            .then(
                jsonPath("$.id").ofString().transform(UUID::fromString).exists(),
                jsonPath("$.listingId").is(session -> session.getString("listingId")),
                jsonPath("$.buyerId").is(session -> session.getString("buyerId")),
                jsonPath("$.status").is("ACTIVE"))
            .checkIf(session -> session.getInt("responseStatus") == 409)
            .then(jsonPath("$.status").ofInt().is(409)))
        .exec(session -> {
          if (session.contains("responseStatus") && session.getInt("responseStatus") == 201) {
            winners.incrementAndGet();
          }
          return session;
        });
  }

  private static String baseUrl(String name, String fallback) {
    return System.getenv().getOrDefault(name, fallback).replaceAll("/+$", "");
  }

  private static int integer(String name, int fallback) {
    return Integer.parseInt(System.getenv().getOrDefault(name, Integer.toString(fallback)));
  }
}
