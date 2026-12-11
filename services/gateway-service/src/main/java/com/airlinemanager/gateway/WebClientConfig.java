package com.airlinemanager.gateway;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
@EnableConfigurationProperties(GatewayProperties.class)
public class WebClientConfig {

    @Bean
    public WebClient authServiceWebClient(GatewayProperties properties) {
        return WebClient.builder()
                .baseUrl(properties.getAuthServiceUrl())
                .build();
    }
}
