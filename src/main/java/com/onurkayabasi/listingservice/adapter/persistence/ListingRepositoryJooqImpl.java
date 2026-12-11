package com.onurkayabasi.listingservice.adapter.persistence;

import static com.onurkayabasi.listingservice.adapter.persistence.jooq.tables.Listings.LISTINGS;

import com.onurkayabasi.listingservice.adapter.persistence.jooq.enums.ListingStatus;
import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.port.ListingRepository;
import java.util.Optional;
import java.util.UUID;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

@Component
final class ListingRepositoryJooqImpl implements ListingRepository {
  private final DSLContext dsl;

  ListingRepositoryJooqImpl(DSLContext dsl) {
    this.dsl = dsl;
  }

  @Override
  public void insert(Listing listing) {
    dsl.insertInto(LISTINGS)
        .set(LISTINGS.ID, listing.id())
        .set(LISTINGS.CREATED_AT, listing.createdAt())
        .set(LISTINGS.UPDATED_AT, listing.updatedAt())
        .set(LISTINGS.SELLER_ID, listing.sellerId())
        .set(LISTINGS.TITLE, listing.title())
        .set(LISTINGS.DESCRIPTION, listing.description())
        .set(LISTINGS.PRICE, listing.price())
        .set(LISTINGS.CURRENCY, listing.currency().getCurrencyCode())
        .set(LISTINGS.STATUS, ListingStatus.valueOf(listing.status().name()))
        .set(LISTINGS.VERSION, listing.version())
        .execute();
  }

  @Override
  public Optional<Listing> findBy(UUID id) {
    return dsl.selectFrom(LISTINGS)
        .where(LISTINGS.ID.eq(id))
        .fetchOptional(RecordMapper::toListing);
  }

  @Override
  public Optional<Listing> findByForUpdate(UUID id) {
    return dsl.selectFrom(LISTINGS)
        .where(LISTINGS.ID.eq(id))
        .forUpdate()
        .fetchOptional(RecordMapper::toListing);
  }

  @Override
  public void update(Listing listing) {
    var updated =
        dsl.update(LISTINGS)
            .set(LISTINGS.UPDATED_AT, listing.updatedAt())
            .set(LISTINGS.TITLE, listing.title())
            .set(LISTINGS.DESCRIPTION, listing.description())
            .set(LISTINGS.PRICE, listing.price())
            .set(LISTINGS.CURRENCY, listing.currency().getCurrencyCode())
            .set(LISTINGS.STATUS, ListingStatus.valueOf(listing.status().name()))
            .set(LISTINGS.VERSION, listing.version())
            .where(LISTINGS.ID.eq(listing.id()))
            .execute();
    if (updated != 1) {
      throw new IllegalStateException("Listing update did not affect one row: " + listing.id());
    }
  }

  @Override
  public boolean update(Listing listing, long expectedVersion) {
    return dsl.update(LISTINGS)
            .set(LISTINGS.UPDATED_AT, listing.updatedAt())
            .set(LISTINGS.TITLE, listing.title())
            .set(LISTINGS.DESCRIPTION, listing.description())
            .set(LISTINGS.PRICE, listing.price())
            .set(LISTINGS.CURRENCY, listing.currency().getCurrencyCode())
            .set(LISTINGS.STATUS, ListingStatus.valueOf(listing.status().name()))
            .set(LISTINGS.VERSION, listing.version())
            .where(LISTINGS.ID.eq(listing.id()))
            .and(LISTINGS.VERSION.eq(expectedVersion))
            .execute()
        == 1;
  }
}
