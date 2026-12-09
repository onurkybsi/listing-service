package com.onurkayabasi.listingservice.adapter.persistence;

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
        record.getCreatedAt(),
        record.getUpdatedAt(),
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
        record.getCreatedAt(),
        record.getUpdatedAt(),
        record.getListingId(),
        record.getBuyerId(),
        record.getReservedAt(),
        record.getExpiresAt(),
        ReservationStatus.valueOf(record.getStatus().getLiteral()));
  }
}
