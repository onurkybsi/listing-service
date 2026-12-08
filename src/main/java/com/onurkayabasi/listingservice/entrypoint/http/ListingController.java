package com.onurkayabasi.listingservice.entrypoint.http;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.usecase.CreateListing;
import com.onurkayabasi.listingservice.usecase.ReadListing;
import com.onurkayabasi.listingservice.usecase.UpdateListing;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.Currency;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Listing HTTP boundary; supplied header identities are trusted without authentication. */
@RestController
@RequestMapping("/listings")
final class ListingController {
  private final CreateListing createListing;
  private final ReadListing readListing;
  private final UpdateListing updateListing;

  ListingController(
      CreateListing createListing, ReadListing readListing, UpdateListing updateListing) {
    this.createListing = createListing;
    this.readListing = readListing;
    this.updateListing = updateListing;
  }

  @PostMapping
  ResponseEntity<Listing> create(
      @RequestHeader("X-User-Id") UUID userId, @Valid @RequestBody Request request) {
    var listing =
        createListing
            .execute(
                new CreateListing.Command(
                    userId,
                    request.title(),
                    request.description(),
                    request.price(),
                    request.currency()))
            .listing();
    return ResponseEntity.created(URI.create("/listings/" + listing.id())).body(listing);
  }

  @GetMapping("/{id}")
  Listing read(@PathVariable UUID id) {
    return readListing.execute(new ReadListing.Command(id)).listing();
  }

  @PutMapping("/{id}")
  Listing update(
      @PathVariable UUID id,
      @RequestHeader("X-User-Id") UUID userId,
      @Valid @RequestBody Request request) {
    return updateListing
        .execute(
            new UpdateListing.Command(
                id,
                userId,
                request.title(),
                request.description(),
                request.price(),
                request.currency()))
        .listing();
  }

  /** Editable listing fields; prices use the currency's minor unit. */
  record Request(
      @NotBlank @Size(max = 200) String title,
      @NotBlank @Size(max = 10000) String description,
      @NotNull @PositiveOrZero Long price,
      @NotNull Currency currency) {}
}
