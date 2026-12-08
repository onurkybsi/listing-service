package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Listing.LISTING;
import static java.time.ZoneOffset.UTC;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.port.ListingRepository;
import java.util.Optional;
import java.util.UUID;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

/** Persists authoritative listing snapshots and uses the caller's transaction for locking reads. */
@Component
final class ListingRepositoryJooqImpl implements ListingRepository {
  private final DSLContext dsl;

  ListingRepositoryJooqImpl(DSLContext dsl) {
    this.dsl = dsl;
  }

  @Override
  public void insert(Listing listing) {
    dsl.insertInto(LISTING)
        .set(LISTING.ID, listing.id())
        .set(LISTING.CREATED_AT, listing.createdAt().atOffset(UTC))
        .set(LISTING.UPDATED_AT, listing.updatedAt().atOffset(UTC))
        .set(LISTING.SELLER_ID, listing.sellerId())
        .set(LISTING.TITLE, listing.title())
        .set(LISTING.DESCRIPTION, listing.description())
        .set(LISTING.PRICE, listing.price())
        .set(LISTING.CURRENCY, listing.currency().getCurrencyCode())
        .set(LISTING.STATUS, listing.status().name())
        .set(LISTING.VERSION, listing.version())
        .execute();
  }

  @Override
  public Optional<Listing> findBy(UUID id) {
    return dsl.selectFrom(LISTING).where(LISTING.ID.eq(id)).fetchOptional(RecordMapper::toListing);
  }

  @Override
  public Optional<Listing> findByForUpdate(UUID id) {
    return dsl.selectFrom(LISTING)
        .where(LISTING.ID.eq(id))
        .forUpdate()
        .fetchOptional(RecordMapper::toListing);
  }

  @Override
  public void update(Listing listing) {
    var updated =
        dsl.update(LISTING)
            .set(LISTING.UPDATED_AT, listing.updatedAt().atOffset(UTC))
            .set(LISTING.TITLE, listing.title())
            .set(LISTING.DESCRIPTION, listing.description())
            .set(LISTING.PRICE, listing.price())
            .set(LISTING.CURRENCY, listing.currency().getCurrencyCode())
            .set(LISTING.STATUS, listing.status().name())
            .set(LISTING.VERSION, listing.version())
            .where(LISTING.ID.eq(listing.id()))
            .execute();
    if (updated != 1) {
      throw new IllegalStateException("Listing update did not affect one row: " + listing.id());
    }
  }
}
