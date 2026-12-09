package com.onurkayabasi.listingservice.entrypoint.kafka;

import com.onurkayabasi.listingservice.domain.ListingChangedEvent;
import com.onurkayabasi.listingservice.usecase.IndexListingChangedEvent;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
final class ListingChangedListener {
  private final IndexListingChangedEvent useCase;

  ListingChangedListener(IndexListingChangedEvent useCase) {
    this.useCase = useCase;
  }

  @KafkaListener(
      id = "listing-changed-listener",
      idIsGroup = false,
      topics = "listing-changed.v1",
      groupId = "${spring.kafka.consumer.group-id}",
      containerFactory = "listingChangedKafkaListenerContainerFactory")
  void listen(ConsumerRecord<String, ListingChangedEvent> record) {
    useCase.execute(new IndexListingChangedEvent.Command(record.value()));
  }
}
