package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.RecordMapper.toListing;
import static com.onurkayabasi.listingservice.adapter.persistence.RecordMapper.toReservation;
import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Listings.LISTINGS;
import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Reservations.RESERVATIONS;
import static java.time.ZoneOffset.UTC;

import com.onurkayabasi.listingservice.adapter.persistence.jooq.enums.ListingStatus;
import com.onurkayabasi.listingservice.adapter.persistence.jooq.enums.ReservationStatus;
import com.onurkayabasi.listingservice.domain.Reservation;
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
    dsl.insertInto(RESERVATIONS)
        .set(RESERVATIONS.ID, reservation.id())
        .set(RESERVATIONS.CREATED_AT, reservation.createdAt().atOffset(UTC))
        .set(RESERVATIONS.UPDATED_AT, reservation.updatedAt().atOffset(UTC))
        .set(RESERVATIONS.LISTING_ID, reservation.listingId())
        .set(RESERVATIONS.BUYER_ID, reservation.buyerId())
        .set(RESERVATIONS.RESERVED_AT, reservation.reservedAt().atOffset(UTC))
        .set(RESERVATIONS.EXPIRES_AT, reservation.expiresAt().atOffset(UTC))
        .set(RESERVATIONS.STATUS, ReservationStatus.valueOf(reservation.status().name()))
        .execute();
  }

  @Override
  public void update(Reservation reservation) {
    var updated =
        dsl.update(RESERVATIONS)
            .set(RESERVATIONS.UPDATED_AT, reservation.updatedAt().atOffset(UTC))
            .set(RESERVATIONS.STATUS, ReservationStatus.valueOf(reservation.status().name()))
            .where(RESERVATIONS.ID.eq(reservation.id()))
            .execute();
    if (updated != 1) {
      throw new IllegalStateException(
          "Reservation update did not affect one row: " + reservation.id());
    }
  }

  @Override
  public Optional<Reservation> findActiveBy(UUID listingId) {
    return dsl.selectFrom(RESERVATIONS)
        .where(RESERVATIONS.LISTING_ID.eq(listingId))
        .and(RESERVATIONS.STATUS.eq(ReservationStatus.ACTIVE))
        .fetchOptional(RecordMapper::toReservation);
  }

  @Override
  public List<ExpiringReservation> findExpiredForUpdateSkipLocked(
      Instant expiresAtUpperBound, int limit) {
    return dsl.select(LISTINGS.asterisk(), RESERVATIONS.asterisk())
        .from(LISTINGS)
        .join(RESERVATIONS)
        .on(RESERVATIONS.LISTING_ID.eq(LISTINGS.ID))
        .where(LISTINGS.STATUS.eq(ListingStatus.RESERVED))
        .and(RESERVATIONS.STATUS.eq(ReservationStatus.ACTIVE))
        .and(RESERVATIONS.EXPIRES_AT.le(expiresAtUpperBound.atOffset(UTC)))
        .orderBy(RESERVATIONS.EXPIRES_AT, LISTINGS.ID)
        .limit(limit)
        .forUpdate()
        .of(LISTINGS, RESERVATIONS)
        .skipLocked()
        .fetch(record ->
            new ExpiringReservation(
                toListing(record.into(LISTINGS)), toReservation(record.into(RESERVATIONS))));
  }
}
