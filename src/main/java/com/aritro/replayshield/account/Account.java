package com.aritro.replayshield.account;

import com.aritro.replayshield.error.InsufficientFundsException;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    private UUID id;

    @Column(name = "account_number", nullable = false, unique = true, length = 32)
    private String accountNumber;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "opening_balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal openingBalance;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Account() {
    }

    private Account(UUID id, String accountNumber, String currency, BigDecimal openingBalance, Instant createdAt) {
        this.id = id;
        this.accountNumber = accountNumber;
        this.currency = normalizeCurrency(currency);
        this.openingBalance = money(openingBalance);
        this.balance = money(openingBalance);
        this.createdAt = createdAt;
    }

    public static Account open(String accountNumber, String currency, BigDecimal openingBalance, Instant now) {
        if (openingBalance.signum() < 0) {
            throw new IllegalArgumentException("Opening balance cannot be negative");
        }
        return new Account(UUID.randomUUID(), accountNumber.trim(), currency, openingBalance, now);
    }

    public void debit(BigDecimal amount) {
        BigDecimal normalized = money(amount);
        if (balance.compareTo(normalized) < 0) {
            throw new InsufficientFundsException(id, balance, normalized);
        }
        balance = balance.subtract(normalized);
    }

    public void credit(BigDecimal amount) {
        balance = balance.add(money(amount));
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String normalizeCurrency(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    public UUID getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getOpeningBalance() {
        return openingBalance;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
