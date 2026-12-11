package com.airlinemanager.network.application.port.in;

import java.util.List;

/** Routes, hubs and audits still waiting for payment longer than the payment timeout. Read without locks. */
public interface ListOverduePaymentsQuery {

    List<OverduePayment> overduePayments();
}
