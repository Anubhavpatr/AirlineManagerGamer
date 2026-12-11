package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;

import java.util.List;

/** Aircraft whose money request waits longer than the payment timeout. Read without locks. */
public interface ListOverduePaymentsQuery {

    List<AircraftId> overduePayments();
}
