package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.domain.model.DailyResult;

import java.time.LocalDate;
import java.util.List;

/**
 * One daily result. {@code carriedLoss}: additive; the unpaid loss of earlier days taken into this one.
 * Round 9 (B5, additive): {@code loanCharges} and {@code structuralProfit = profit − loanCharges}. Round 10 (B1,
 * additive): {@code payroll}; {@code structuralProfit = profit − loanCharges − payroll}.
 */
record ResultResponse(LocalDate gameDay, long revenue, long costs, long profit, String status, long carriedLoss,
                      List<LineDto> lines, long loanCharges, long structuralProfit, long payroll) {

    record LineDto(String routeId, long passengers, long revenue, long costs) {
    }

    static ResultResponse from(DailyResult r) {
        return new ResultResponse(r.gameDay(), r.revenue(), r.costs(), r.profit(), r.status().name(), r.carriedLoss(),
                r.lines().stream().map(l -> new LineDto(l.routeId().toString(), l.passengers(), l.revenue(),
                        l.costs())).toList(), r.loanCharges(), r.structuralProfit(), r.payroll());
    }
}
