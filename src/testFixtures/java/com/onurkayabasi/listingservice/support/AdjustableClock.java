package com.onurkayabasi.listingservice.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

public final class AdjustableClock extends Clock { // NOSONAR
  private final AtomicReference<Instant> instant;
  private final ZoneId zone;

  AdjustableClock(Instant instant, ZoneId zone) {
    this(new AtomicReference<>(instant), zone);
  }

  private AdjustableClock(AtomicReference<Instant> instant, ZoneId zone) {
    this.instant = instant;
    this.zone = zone;
  }

  @Override
  public ZoneId getZone() {
    return zone;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    return new AdjustableClock(instant, zone);
  }

  @Override
  public Instant instant() {
    return instant.get();
  }

  public void setInstant(Instant instant) {
    this.instant.set(instant);
  }
}
