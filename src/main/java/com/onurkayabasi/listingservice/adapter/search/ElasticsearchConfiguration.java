package com.onurkayabasi.listingservice.adapter.search;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.rest5_client.Rest5ClientTransport;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import java.net.URISyntaxException;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public final class ElasticsearchConfiguration {
  ElasticsearchConfiguration() {}

  @Bean(destroyMethod = "close")
  static Rest5ClientTransport elasticsearchTransport(
      @Value("${elasticsearch.url:http://localhost:${ELASTICSEARCH_PORT:9200}}") String url)
      throws URISyntaxException {
    var client =
        Rest5Client.builder(HttpHost.create(url))
            .setConnectionConfigCallback(connection ->
                connection
                    .setConnectTimeout(Timeout.ofSeconds(1))
                    .setSocketTimeout(Timeout.ofSeconds(2)))
            .setRequestConfigCallback(request ->
                request
                    .setConnectionRequestTimeout(Timeout.ofMilliseconds(100))
                    .setResponseTimeout(Timeout.ofSeconds(2)))
            .build();
    return new Rest5ClientTransport(client, new JacksonJsonpMapper());
  }

  @Bean
  static ElasticsearchClient elasticsearchClient(Rest5ClientTransport transport) {
    return new ElasticsearchClient(transport);
  }
}
