package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** JPA mapping of {@code bank}: reference data seeded by migration, read-only. */
@Entity
@Immutable
@Table(name = "bank")
class BankJpaEntity {

    @Id
    @Column(name = "bank_id")
    private String bankId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "unlock_research_id")
    private String unlockResearchId;

    @Column(name = "max_outstanding", nullable = false)
    private long maxOutstanding;

    @Column(name = "terms_weeks", nullable = false)
    private int[] termsWeeks;

    @Column(name = "min_rate_bp", nullable = false)
    private int minRateBp;

    @Column(name = "max_rate_bp", nullable = false)
    private int maxRateBp;

    @Column(name = "sort_order", nullable = false)
    private short sortOrder;

    protected BankJpaEntity() {
    }

    String getBankId() { return bankId; }
    String getName() { return name; }
    String getUnlockResearchId() { return unlockResearchId; }
    long getMaxOutstanding() { return maxOutstanding; }
    int[] getTermsWeeks() { return termsWeeks; }
    int getMinRateBp() { return minRateBp; }
    int getMaxRateBp() { return maxRateBp; }
}
