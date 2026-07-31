package com.aritro.replayshield.error;

import java.math.BigDecimal;
import java.util.UUID;

public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException(UUID accountId, BigDecimal available, BigDecimal requested) {
        super("Insufficient funds for account %s: available=%s requested=%s"
                .formatted(accountId, available, requested));
    }
}
