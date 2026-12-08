package com.onurkayabasi.listingservice.dto;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.Reservation;

/** Reserved listing and active reservation read under the listing lock for expiry processing. */
public record ExpiringReservation(Listing listing, Reservation reservation) {}
