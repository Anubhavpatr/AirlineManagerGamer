package com.airlinemanager.banking.domain.model;

import java.util.List;

/** The five banks exactly as seeded by {@code V1__create_banking.sql} (brief section B). */
public final class BankFixtures {

    public static final Bank MINIBANK = new Bank(new BankId("MINIBANK"), "Minibank", null, 2_000_000,
            List.of(4, 8, 12), 800, 1600);
    public static final Bank HARBOUR = new Bank(new BankId("HARBOUR"), "Harbour Bank", "GEN-BANK-1", 8_000_000,
            List.of(4, 8, 12, 26), 600, 1300);
    public static final Bank NORTHLINE = new Bank(new BankId("NORTHLINE"), "Northline Credit", "GEN-BANK-2",
            25_000_000, List.of(8, 12, 26, 52), 500, 1100);
    public static final Bank SUMMIT = new Bank(new BankId("SUMMIT"), "Summit Capital", "GEN-BANK-3", 80_000_000,
            List.of(8, 12, 26, 52), 450, 950);
    public static final Bank ATLAS = new Bank(new BankId("ATLAS"), "Atlas Global Bank", "GEN-BANK-4", 250_000_000,
            List.of(12, 26, 52, 104), 400, 800);

    public static final List<Bank> ALL = List.of(MINIBANK, HARBOUR, NORTHLINE, SUMMIT, ATLAS);

    private BankFixtures() {
    }
}
