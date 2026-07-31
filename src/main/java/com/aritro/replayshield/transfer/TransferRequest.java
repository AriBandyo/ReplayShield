package com.aritro.replayshield.transfer;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

public record TransferRequest(
        @NotNull UUID sourceAccountId,
        @NotNull UUID destinationAccountId,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount,
        @NotNull @Pattern(regexp = "[A-Za-z]{3}") String currency,
        @Size(max = 140) String reference
) {
    public String normalizedCurrency() {
        return currency.trim().toUpperCase(Locale.ROOT);
    }

    public String normalizedReference() {
        return reference == null ? "" : reference.trim();
    }
}
