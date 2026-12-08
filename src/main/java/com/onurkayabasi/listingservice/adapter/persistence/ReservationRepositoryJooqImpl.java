package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.RecordMapper.toListing;
import static com.onurkayabasi.listingservice.adapter.persistence.RecordMapper.toReservation;
import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Listing.LISTING;
import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Reservation.RESERVATION;
import static java.time.ZoneOffset.UTC;

import com.onurkayabasi.listingservice.domain.ListingStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
import com.onurkayabasi.listingservice.domain.ReservationStatus;
import com.onurkayabasi.listingservice.dto.ExpiringReservation;
import com.onurkayabasi.listingservice.port.ReservationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

/**
 * Claims reserved listings and their active expired holds together, locking both rows until commit.
 */
@Component
final class ReservationRepositoryJooqImpl implements ReservationRepository {
  private final DSLContext dsl;

  ReservationRepositoryJooqImpl(DSLContext dsl) {
    this.dsl = dsl;
  }

  @Override
  public void insert(Reservation reservation) {
    dsl.insertInto(RESERVATION)
        .set(RESERVATION.ID, reservation.id())
        .set(RESERVATION.CREATED_AT, reservation.createdAt().atOffset(UTC))
        .set(RESERVATION.UPDATED_AT, reservation.updatedAt().atOffset(UTC))
        .set(RESERVATION.LISTING_ID, reservation.listingId())
        .set(RESERVATION.BUYER_ID, reservation.buyerId())
        .set(RESERVATION.STATUS, reservation.status().name())
        .set(RESERVATION.RESERVED_AT, reservation.reservedAt().atOffset(UTC))
        .set(RESERVATION.EXPIRES_AT, reservation.expiresAt().atOffset(UTC))
        .execute();
  }

  @Override
  public void update(Reservation reservation) {
    var updated =
        dsl.update(RESERVATION)
            .set(RESERVATION.UPDATED_AT, reservation.updatedAt().atOffset(UTC))
            .set(RESERVATION.STATUS, reservation.status().name())
            .where(RESERVATION.ID.eq(reservation.id()))
            .execute();
    if (updated != 1) {
      throw new IllegalStateException(
          "Reservation update did not affect one row: " + reservation.id());
    }
  }

  @Override
  public Optional<Reservation> findActiveBy(UUID listingId) {
    return dsl.selectFrom(RESERVATION)
        .where(RESERVATION.LISTING_ID.eq(listingId))
        .and(RESERVATION.STATUS.eq(ReservationStatus.ACTIVE.name()))
        .fetchOptional(RecordMapper::toReservation);
  }

  @Override
  public List<ExpiringReservation> findExpiredForUpdateSkipLocked(
      Instant expiresAtUpperBound, int limit) {
    return dsl.select(LISTING.asterisk(), RESERVATION.asterisk())
        .from(LISTING)
        .join(RESERVATION)
        .on(RESERVATION.LISTING_ID.eq(LISTING.ID))
        .where(LISTING.STATUS.eq(ListingStatus.RESERVED.name()))
        .and(RESERVATION.STATUS.eq(ReservationStatus.ACTIVE.name()))
        .and(RESERVATION.EXPIRES_AT.le(expiresAtUpperBound.atOffset(UTC)))
        .orderBy(RESERVATION.EXPIRES_AT, LISTING.ID)
        .limit(limit)
        .forUpdate()
        .of(LISTING, RESERVATION)
        .skipLocked()
        .fetch(record ->
            new ExpiringReservation(
                toListing(record.into(LISTING)), toReservation(record.into(RESERVATION))));
  }
}
