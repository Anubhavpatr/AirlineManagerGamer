package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.wallet.domain.model.Currency;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Income and expenses of one currency in a period, in total and per {@link CashFlowCategory}
 * (ADR 0025). Only movements that changed the balance count; a rejected debit does not.
 * {@code expenses} is a positive magnitude, and {@code net = income − expenses}. Arithmetic is
 * exact: an overflow throws rather than wrapping.
 *
 * @param byCategory every category, always, in declaration order (zeros included)
 */
public record CashFlowSummary(CashFlowPeriod period, Currency currency, long income, long expenses,
                              List<CategoryTotal> byCategory) {

    public CashFlowSummary {
        byCategory = List.copyOf(byCategory);
    }

    public long net() {
        return Math.subtractExact(income, expenses);
    }

    /** Folds the database's per-reason totals into categories with {@link CashFlowCategory#of(String)}. */
    public static CashFlowSummary of(CashFlowPeriod period, Currency currency, List<ReasonTotal> totals) {
        Map<CashFlowCategory, CategoryTotal> byCategory = new EnumMap<>(CashFlowCategory.class);
        for (CashFlowCategory category : CashFlowCategory.values()) {
            byCategory.put(category, CategoryTotal.empty(category));
        }
        long income = 0;
        long expenses = 0;
        for (ReasonTotal total : totals) {
            if (!total.outcome().movedMoney()) {
                continue;
            }
            CashFlowCategory category = CashFlowCategory.of(total.reason());
            byCategory.put(category, byCategory.get(category).plus(total));
            if (total.outcome() == MovementOutcome.CREDITED) {
                income = Math.addExact(income, total.amount());
            } else {
                expenses = Math.addExact(expenses, total.amount());
            }
        }
        return new CashFlowSummary(period, currency, income, expenses, List.copyOf(byCategory.values()));
    }

    /** One category's share of the summary. {@code count} is the number of movements that moved money. */
    public record CategoryTotal(CashFlowCategory category, long income, long expenses, long count) {

        static CategoryTotal empty(CashFlowCategory category) {
            return new CategoryTotal(category, 0, 0, 0);
        }

        public long net() {
            return Math.subtractExact(income, expenses);
        }

        CategoryTotal plus(ReasonTotal total) {
            boolean credit = total.outcome() == MovementOutcome.CREDITED;
            return new CategoryTotal(category,
                    credit ? Math.addExact(income, total.amount()) : income,
                    credit ? expenses : Math.addExact(expenses, total.amount()),
                    Math.addExact(count, total.count()));
        }
    }
}
