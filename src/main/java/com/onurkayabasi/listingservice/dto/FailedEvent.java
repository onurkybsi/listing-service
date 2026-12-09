package com.onurkayabasi.listingservice.dto;

public record FailedEvent<T>(T event, String originalTopic, String error) {}
