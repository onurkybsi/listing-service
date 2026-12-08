package com.onurkayabasi.listingservice.entrypoint.http;

import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.usecase.CancelReservation;
import com.onurkayabasi.listingservice.usecase.ReserveListing;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Reservation creation and buyer cancellation; payment completion has no HTTP endpoint. */
@RestController
@RequestMapping("/listings/{listingId}/reservations")
final class ReservationController {
  private final CancelReservation cancelReservation;
  private final ReserveListing reserveListing;

  ReservationController(CancelReservation cancelReservation, ReserveListing reserveListing) {
    this.cancelReservation = cancelReservation;
    this.reserveListing = reserveListing;
  }

  @PostMapping
  ResponseEntity<Reservation> create(
      @PathVariable UUID listingId, @RequestHeader("X-User-Id") UUID userId) {
    var reservation =
        reserveListing.execute(new ReserveListing.Command(listingId, userId)).reservation();
    return ResponseEntity.created(
            URI.create("/listings/" + listingId + "/reservations/" + reservation.id()))
        .body(reservation);
  }

  @DeleteMapping("/{reservationId}")
  Reservation cancel(
      @PathVariable UUID listingId,
      @PathVariable UUID reservationId,
      @RequestHeader("X-User-Id") UUID userId) {
    return cancelReservation
        .execute(new CancelReservation.Command(reservationId, listingId, userId))
        .reservation();
  }
}
