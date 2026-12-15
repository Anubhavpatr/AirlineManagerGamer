package com.airlinemanager.gateway;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.LinkedHashMap;
import java.util.Map;

@Configuration
@EnableConfigurationProperties(GatewayProperties.class)
public class WebClientConfig {

    @Bean
    public WebClient downstreamWebClient() {
        return WebClient.builder().build();
    }

    /** Path prefix → downstream base URL. Add a line per new service. */
    @Bean
    public Map<String, String> gatewayRoutes(GatewayProperties properties) {
        Map<String, String> routes = new LinkedHashMap<>();
        routes.put("/api/auth/", properties.getAuthServiceUrl());
        routes.put("/api/players/", properties.getPlayerServiceUrl());
        routes.put("/api/wallets/", properties.getWalletServiceUrl());
        routes.put("/api/home/", properties.getHomeViewServiceUrl());
        routes.put("/api/world/", properties.getWorldServiceUrl());
        routes.put("/api/network/", properties.getNetworkServiceUrl());
        routes.put("/api/fleet/", properties.getFleetServiceUrl());
        routes.put("/api/operations/", properties.getOperationsServiceUrl());
        routes.put("/api/research/", properties.getResearchServiceUrl());
        routes.put("/api/banking/", properties.getBankingServiceUrl());
        routes.put("/api/progression/", properties.getProgressionServiceUrl());
        routes.put("/api/staff/", properties.getStaffServiceUrl());
        routes.put("/api/cargo/", properties.getCargoServiceUrl());
        return routes;
    }
}
