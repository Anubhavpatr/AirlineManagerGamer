package com.airlinemanager.wallet.adapter.in.web;

import com.airlinemanager.wallet.domain.cashflow.CashFlowSummary;

import java.util.List;

/**
 * {@code { from, to, income, expenses, net, byCategory }}. {@code expenses} is a positive
 * magnitude, and {@code net = income − expenses}. {@code byCategory} lists every category in a fixed
 * order, zeros included.
 */
record CashFlowSummaryResponse(String from, String to, long income, long expenses, long net,
                               List<Category> byCategory) {

    static CashFlowSummaryResponse from(CashFlowSummary s) {
        return new CashFlowSummaryResponse(s.period().from().toString(), s.period().to().toString(),
                s.income(), s.expenses(), s.net(),
                s.byCategory().stream()
                        .map(c -> new Category(c.category().code(), c.income(), c.expenses(), c.net(), c.count()))
                        .toList());
    }

    record Category(String category, long income, long expenses, long net, long count) {
    }
}
