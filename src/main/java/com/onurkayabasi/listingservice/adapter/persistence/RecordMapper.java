package com.onurkayabasi.listingservice.adapter.persistence;

import com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.records.ListingsRecord;
import com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.records.ReservationsRecord;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import java.util.Currency;

/** Keeps generated SQL records inside the persistence boundary. */
final class RecordMapper {
  private RecordMapper() {}

  static Listing toListing(ListingsRecord record) {
    return new Listing(
        record.getId(),
        record.getSellerId(),
        record.getCreatedAt().toInstant(),
        record.getVersion(),
        record.getTitle(),
        record.getDescription(),
        record.getPrice(),
        Currency.getInstance(record.getCurrency()),
        ListingStatus.valueOf(record.getStatus().getLiteral()),
        record.getUpdatedAt().toInstant());
  }

  static Reservation toReservation(ReservationsRecord record) {
    return new Reservation(
        record.getId(),
        record.getCreatedAt().toInstant(),
        record.getUpdatedAt().toInstant(),
        record.getListingId(),
        record.getBuyerId(),
        record.getReservedAt().toInstant(),
        record.getExpiresAt().toInstant(),
        ReservationStatus.valueOf(record.getStatus().getLiteral()));
  }
}
