package com.onurkayabasi.listingservice.dto;

import com.onurkayabasi.listingservice.domain.Listing;
import com.onurkayabasi.listingservice.domain.Reservation;

public record ExpiringReservation(Listing listing, Reservation reservation) {}
