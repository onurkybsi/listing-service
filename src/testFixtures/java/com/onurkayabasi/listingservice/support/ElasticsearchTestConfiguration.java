package com.onurkayabasi.listingservice.support;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.onurkayabasi.listingservice.adapter.search.ElasticsearchConfiguration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

@TestConfiguration(proxyBeanMethods = false)
@Import(ElasticsearchConfiguration.class)
final class ElasticsearchTestConfiguration {
  private ElasticsearchTestConfiguration() {}

  @Bean(initMethod = "start", destroyMethod = "stop")
  @SuppressWarnings("resource") // Bean destroy stops the container.
  static GenericContainer<?> elasticsearch() {
    return new GenericContainer<>("docker.elastic.co/elasticsearch/elasticsearch:9.6.0")
        .withEnv("discovery.type", "single-node")
        .withEnv("xpack.security.enabled", "false")
        .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
        .withExposedPorts(9200)
        .waitingFor(Wait.forHttp("/"));
  }

  @Bean
  static DynamicPropertyRegistrar elasticsearchProperties(
      @Qualifier("elasticsearch") GenericContainer<?> elasticsearch) {
    return registry ->
        registry.add(
            "elasticsearch.url",
            () -> "http://" + elasticsearch.getHost() + ":" + elasticsearch.getMappedPort(9200));
  }

  @Bean(initMethod = "resetIndex")
  static ElasticsearchTestSupport elasticsearchTestSupport(ElasticsearchClient client) {
    return new ElasticsearchTestSupport(client);
  }
}
