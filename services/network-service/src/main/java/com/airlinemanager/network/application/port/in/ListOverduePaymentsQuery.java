package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.RouteId;

import java.util.List;

/** Routes still waiting for payment longer than the payment timeout. Read without locks. */
public interface ListOverduePaymentsQuery {

    List<RouteId> overduePayments();
}
