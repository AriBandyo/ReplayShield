package com.aritro.replayshield.reconciliation;

import com.aritro.replayshield.account.Account;
import com.aritro.replayshield.account.AccountRepository;
import com.aritro.replayshield.error.ResourceNotFoundException;
import com.aritro.replayshield.ledger.LedgerEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

@Service
public class ReconciliationService {

    private static final BigDecimal TOLERANCE = new BigDecimal("0.00");

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final Clock clock;

    public ReconciliationService(
            AccountRepository accountRepository,
            LedgerEntryRepository ledgerEntryRepository
    ) {
        this(accountRepository, ledgerEntryRepository, Clock.systemUTC());
    }

    ReconciliationService(
            AccountRepository accountRepository,
            LedgerEntryRepository ledgerEntryRepository,
            Clock clock
    ) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ReconciliationResponse reconcile(UUID accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));

        BigDecimal ledgerMovement = money(
                ledgerEntryRepository.sumSignedAmountByAccountId(accountId)
        );
        BigDecimal expected = money(account.getOpeningBalance().add(ledgerMovement));
        BigDecimal stored = money(account.getBalance());
        BigDecimal drift = money(stored.subtract(expected));

        return new ReconciliationResponse(
                account.getId(),
                account.getCurrency(),
                account.getOpeningBalance(),
                ledgerMovement,
                expected,
                stored,
                drift,
                ledgerEntryRepository.countByAccountId(accountId),
                drift.abs().compareTo(TOLERANCE) <= 0,
                Instant.now(clock)
        );
    }

    private BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_EVEN);
    }
}
