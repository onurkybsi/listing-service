package com.onurkayabasi.listingservice.adapter.persistence;

import com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.records.ListingRecord;
import com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.records.ReservationRecord;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import java.util.Currency;

/** Keeps generated SQL records inside the persistence boundary. */
final class RecordMapper {
  private RecordMapper() {}

  static Listing toListing(ListingRecord record) {
    return new Listing(
        record.getId(),
        record.getSellerId(),
        record.getCreatedAt().toInstant(),
        record.getVersion(),
        record.getTitle(),
        record.getDescription(),
        record.getPrice(),
        Currency.getInstance(record.getCurrency()),
        ListingStatus.valueOf(record.getStatus()),
        record.getUpdatedAt().toInstant());
  }

  static Reservation toReservation(ReservationRecord record) {
    return new Reservation(
        record.getId(),
        record.getCreatedAt().toInstant(),
        record.getListingId(),
        record.getBuyerId(),
        ReservationStatus.valueOf(record.getStatus()),
        record.getReservedAt().toInstant(),
        record.getExpiresAt().toInstant(),
        record.getUpdatedAt().toInstant());
  }
}
