package com.onurkayabasi.listingservice.dto;

import com.onurkayabasi.domain.Listing;
import com.onurkayabasi.domain.Reservation;

/** Reserved listing and active reservation read under the listing lock for expiry processing. */
public record ExpiringReservation(Listing listing, Reservation reservation) {}
