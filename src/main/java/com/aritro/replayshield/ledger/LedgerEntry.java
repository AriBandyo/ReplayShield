package com.aritro.replayshield.ledger;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    private UUID id;

    @Column(name = "transfer_id", nullable = false)
    private UUID transferId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 16)
    private EntryType entryType;

    @Column(name = "signed_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal signedAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerEntry() {
    }

    private LedgerEntry(
            UUID transferId,
            UUID accountId,
            EntryType entryType,
            BigDecimal signedAmount,
            String currency,
            Instant createdAt
    ) {
        this.id = UUID.randomUUID();
        this.transferId = transferId;
        this.accountId = accountId;
        this.entryType = entryType;
        this.signedAmount = signedAmount;
        this.currency = currency;
        this.createdAt = createdAt;
    }

    public static LedgerEntry debit(UUID transferId, UUID accountId, BigDecimal amount, String currency, Instant now) {
        return new LedgerEntry(transferId, accountId, EntryType.DEBIT, amount.negate(), currency, now);
    }

    public static LedgerEntry credit(UUID transferId, UUID accountId, BigDecimal amount, String currency, Instant now) {
        return new LedgerEntry(transferId, accountId, EntryType.CREDIT, amount, currency, now);
    }

    public UUID getId() {
        return id;
    }

    public UUID getTransferId() {
        return transferId;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public EntryType getEntryType() {
        return entryType;
    }

    public BigDecimal getSignedAmount() {
        return signedAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
