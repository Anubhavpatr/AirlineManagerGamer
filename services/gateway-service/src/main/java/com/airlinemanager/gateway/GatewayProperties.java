package com.airlinemanager.gateway;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.routes")
public class GatewayProperties {

    private String authServiceUrl = "http://localhost:8081";
    private String playerServiceUrl = "http://localhost:8082";
    private String walletServiceUrl = "http://localhost:8083";
    private String homeViewServiceUrl = "http://localhost:8084";
    private String worldServiceUrl = "http://localhost:8085";

    public String getAuthServiceUrl() {
        return authServiceUrl;
    }

    public void setAuthServiceUrl(String authServiceUrl) {
        this.authServiceUrl = authServiceUrl;
    }

    public String getPlayerServiceUrl() {
        return playerServiceUrl;
    }

    public void setPlayerServiceUrl(String playerServiceUrl) {
        this.playerServiceUrl = playerServiceUrl;
    }

    public String getWalletServiceUrl() {
        return walletServiceUrl;
    }

    public void setWalletServiceUrl(String walletServiceUrl) {
        this.walletServiceUrl = walletServiceUrl;
    }

    public String getHomeViewServiceUrl() {
        return homeViewServiceUrl;
    }

    public void setHomeViewServiceUrl(String homeViewServiceUrl) {
        this.homeViewServiceUrl = homeViewServiceUrl;
    }

    public String getWorldServiceUrl() {
        return worldServiceUrl;
    }

    public void setWorldServiceUrl(String worldServiceUrl) {
        this.worldServiceUrl = worldServiceUrl;
    }
}
