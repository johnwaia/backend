// src/main/java/com/example/demo/config/PrimClientConfig.java
package com.example.demo.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class PrimClientConfig {

  private static final Logger log = LoggerFactory.getLogger(PrimClientConfig.class);

  @Value("${prim.base-url}")
  private String primBaseUrl;

  @Value("${prim.api-key}")
  private String primApiKey;

  @Bean(name = "primWebClient")
  public WebClient primWebClient() {
    final String raw = primApiKey == null ? "" : primApiKey;
    final String key = raw.trim(); // enlève espaces / \r\n éventuels

    ExchangeStrategies strategies = ExchangeStrategies.builder()
        .codecs(c -> c.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
        .build();

    return WebClient.builder()
        .baseUrl(primBaseUrl)
        .defaultHeader("apikey", key)                 // ✅ seul header exigé par PRIM
        .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
        .exchangeStrategies(strategies)
        .filter(logRequest(key))
        .build();
  }

  private ExchangeFilterFunction logRequest(String key) {
    return ExchangeFilterFunction.ofRequestProcessor(req -> {
      String masked = (key == null || key.length() < 6)
          ? "****"
          : key.substring(0, 2) + "…" + key.substring(key.length() - 2) +
            " (len=" + key.length() + ")";
      log.info("[primWebClient] {} {} (apikey={})", req.method(), req.url(), masked);
      return reactor.core.publisher.Mono.just(req);
    });
  }
}
