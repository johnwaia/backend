package com.example.demo.config;

import io.netty.handler.logging.LogLevel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.transport.logging.AdvancedByteBufFormat;

@Configuration
public class PrimClientConfig {

    @Value("${prim.base-url:https://prim.iledefrance-mobilites.fr/marketplace/v2}")
    private String baseUrl;

    /**
     * Pour PRIM/Navitia, la clé est généralement passée dans le header "apikey".
     * Configure aussi un buffer plus large si les payloads sont importants.
     */
    @Bean("primWebClient")
    public WebClient primWebClient(@Value("${prim.api-key:}") String apiKey) {
        HttpClient httpClient = HttpClient.create()
                .compress(true)
                .wiretap("reactor.netty.http.client.HttpClient",
                        LogLevel.DEBUG, AdvancedByteBufFormat.TEXTUAL);

        ExchangeStrategies strategies = ExchangeStrategies.builder()
                .codecs(cfg -> cfg.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                .build();

        WebClient.Builder builder = WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .exchangeStrategies(strategies);

        if (apiKey != null && !apiKey.isBlank()) {
            builder.defaultHeader("apikey", apiKey);
        }

        return builder.build();
    }
}
