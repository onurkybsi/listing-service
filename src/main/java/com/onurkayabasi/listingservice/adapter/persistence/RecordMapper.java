package com.onurkayabasi.listingservice.adapter.persistence;

import static java.time.ZoneOffset.UTC;

import com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.records.ListingsRecord;
import com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.records.ReservationsRecord;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import java.util.Currency;

final class RecordMapper {
  private RecordMapper() {}

  static Listing toListing(ListingsRecord record) {
    return new Listing(
        record.getId(),
        record.getCreatedAt().withOffsetSameInstant(UTC),
        record.getUpdatedAt().withOffsetSameInstant(UTC),
        record.getSellerId(),
        record.getTitle(),
        record.getDescription(),
        record.getPrice(),
        Currency.getInstance(record.getCurrency()),
        ListingStatus.valueOf(record.getStatus().getLiteral()),
        record.getVersion());
  }

  static Reservation toReservation(ReservationsRecord record) {
    return new Reservation(
        record.getId(),
        record.getCreatedAt().withOffsetSameInstant(UTC),
        record.getUpdatedAt().withOffsetSameInstant(UTC),
        record.getListingId(),
        record.getBuyerId(),
        record.getReservedAt().withOffsetSameInstant(UTC),
        record.getExpiresAt().withOffsetSameInstant(UTC),
        ReservationStatus.valueOf(record.getStatus().getLiteral()));
  }
}
