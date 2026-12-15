package com.airlinemanager.gateway;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.routes")
public class GatewayProperties {

    private String authServiceUrl = "http://localhost:8081";
    private String playerServiceUrl = "http://localhost:8082";
    private String walletServiceUrl = "http://localhost:8083";
    private String homeViewServiceUrl = "http://localhost:8084";
    private String worldServiceUrl = "http://localhost:8085";
    private String networkServiceUrl = "http://localhost:8086";
    private String fleetServiceUrl = "http://localhost:8087";
    private String operationsServiceUrl = "http://localhost:8088";
    private String researchServiceUrl = "http://localhost:8090";
    private String bankingServiceUrl = "http://localhost:8091";
    private String progressionServiceUrl = "http://localhost:8089";
    private String staffServiceUrl = "http://localhost:8092";
    private String cargoServiceUrl = "http://localhost:8093";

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

    public String getNetworkServiceUrl() {
        return networkServiceUrl;
    }

    public void setNetworkServiceUrl(String networkServiceUrl) {
        this.networkServiceUrl = networkServiceUrl;
    }

    public String getFleetServiceUrl() {
        return fleetServiceUrl;
    }

    public void setFleetServiceUrl(String fleetServiceUrl) {
        this.fleetServiceUrl = fleetServiceUrl;
    }

    public String getOperationsServiceUrl() {
        return operationsServiceUrl;
    }

    public void setOperationsServiceUrl(String operationsServiceUrl) {
        this.operationsServiceUrl = operationsServiceUrl;
    }

    public String getResearchServiceUrl() {
        return researchServiceUrl;
    }

    public void setResearchServiceUrl(String researchServiceUrl) {
        this.researchServiceUrl = researchServiceUrl;
    }

    public String getBankingServiceUrl() {
        return bankingServiceUrl;
    }

    public void setBankingServiceUrl(String bankingServiceUrl) {
        this.bankingServiceUrl = bankingServiceUrl;
    }

    public String getProgressionServiceUrl() {
        return progressionServiceUrl;
    }

    public void setProgressionServiceUrl(String progressionServiceUrl) {
        this.progressionServiceUrl = progressionServiceUrl;
    }

    public String getStaffServiceUrl() {
        return staffServiceUrl;
    }

    public void setStaffServiceUrl(String staffServiceUrl) {
        this.staffServiceUrl = staffServiceUrl;
    }

    public String getCargoServiceUrl() {
        return cargoServiceUrl;
    }

    public void setCargoServiceUrl(String cargoServiceUrl) {
        this.cargoServiceUrl = cargoServiceUrl;
    }
}
