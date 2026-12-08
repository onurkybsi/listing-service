package com.onurkayabasi.listingservice.dto;

/** Original validated event of any type, its contract topic, and a failure diagnostic. */
public record FailedEvent<T>(T event, String originalTopic, String error) {}
