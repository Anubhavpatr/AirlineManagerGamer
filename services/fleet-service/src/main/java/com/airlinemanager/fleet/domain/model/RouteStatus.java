package com.airlinemanager.fleet.domain.model;

/** A route as Fleet's replica knows it: from {@code network.RouteOpened} and {@code network.RouteClosed}. */
public enum RouteStatus {
    ACTIVE,
    CLOSED
}
