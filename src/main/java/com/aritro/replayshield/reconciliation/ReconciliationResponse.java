package com.aritro.replayshield.reconciliation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ReconciliationResponse(
        UUID accountId,
        String currency,
        BigDecimal openingBalance,
        BigDecimal ledgerMovement,
        BigDecimal expectedBalance,
        BigDecimal storedBalance,
        BigDecimal drift,
        long ledgerEntryCount,
        boolean consistent,
        Instant checkedAt
) {
}
