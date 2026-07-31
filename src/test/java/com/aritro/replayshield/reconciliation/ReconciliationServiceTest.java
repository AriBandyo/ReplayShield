package com.aritro.replayshield.reconciliation;

import com.aritro.replayshield.account.Account;
import com.aritro.replayshield.account.AccountRepository;
import com.aritro.replayshield.ledger.LedgerEntryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReconciliationServiceTest {

    @Test
    void reportsZeroDriftWhenBalanceMatchesOpeningBalancePlusLedgerMovement() {
        AccountRepository accounts = mock(AccountRepository.class);
        LedgerEntryRepository ledger = mock(LedgerEntryRepository.class);
        Instant now = Instant.parse("2026-07-29T12:00:00Z");

        Account account = Account.open("10000001", "CAD", new BigDecimal("500.00"), now);
        account.debit(new BigDecimal("70.00"));

        when(accounts.findById(account.getId())).thenReturn(Optional.of(account));
        when(ledger.sumSignedAmountByAccountId(account.getId()))
                .thenReturn(new BigDecimal("-70.00"));
        when(ledger.countByAccountId(account.getId())).thenReturn(1L);

        ReconciliationService service = new ReconciliationService(
                accounts,
                ledger,
                Clock.fixed(now, ZoneOffset.UTC)
        );

        ReconciliationResponse response = service.reconcile(account.getId());

        assertThat(response.expectedBalance()).isEqualByComparingTo("430.00");
        assertThat(response.storedBalance()).isEqualByComparingTo("430.00");
        assertThat(response.drift()).isEqualByComparingTo("0.00");
        assertThat(response.consistent()).isTrue();
    }
}
