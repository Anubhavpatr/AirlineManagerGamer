package com.airlinemanager.banking.domain.model;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class LoanRequestIdsTest {

    private static final LoanId LOAN = LoanId.of("11111111-1111-1111-1111-111111111111");

    @Test
    void areUuidV5OfTheNamespaceAndTheName() {
        // expected values from Python: uuid.uuid5(NAMESPACE, "loan:<id>:disburse") and ":installment:1"
        assertThat(LoanRequestIds.disbursement(LOAN).value())
                .isEqualTo(UUID.fromString("fad5de66-3078-5ad8-a5e9-2d52bda322e2"));
        assertThat(LoanRequestIds.installment(LOAN, 1).value())
                .isEqualTo(UUID.fromString("740f30ea-3f83-5c77-8051-fc866a3aaa1e"));
        assertThat(LoanRequestIds.disbursement(LOAN).value().version()).isEqualTo(5);
    }

    @Test
    void areDeterministicAndDistinct() {
        assertThat(LoanRequestIds.installment(LOAN, 2)).isEqualTo(LoanRequestIds.installment(LOAN, 2));
        assertThat(LoanRequestIds.installment(LOAN, 2)).isNotEqualTo(LoanRequestIds.installment(LOAN, 3));
        assertThat(LoanRequestIds.repayment(LOAN, 1)).isNotEqualTo(LoanRequestIds.installment(LOAN, 1));
        RequestId refunded = LoanRequestIds.installment(LOAN, 1);
        assertThat(LoanRequestIds.refund(LOAN, refunded)).isNotEqualTo(refunded);
    }
}
