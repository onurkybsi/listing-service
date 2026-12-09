package com.onurkayabasi.listingservice.support;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ElasticsearchTestSupport {
  private static final String INDEX = "listings-v1";

  private final ElasticsearchClient client;

  ElasticsearchTestSupport(ElasticsearchClient client) {
    this.client = client;
  }

  public ElasticsearchClient client() {
    return client;
  }

  public void refreshIndex() throws IOException {
    client.indices().refresh(request -> request.index(INDEX));
  }

  public void resetIndex() throws IOException {
    if (client.indices().exists(request -> request.index(INDEX)).value()) {
      client.indices().delete(request -> request.index(INDEX));
    }
    var mapping = Files.readString(Path.of("infrastructure/elasticsearch/listings.json"));
    client.indices().create(request -> request.index(INDEX).withJson(new StringReader(mapping)));
  }
}
