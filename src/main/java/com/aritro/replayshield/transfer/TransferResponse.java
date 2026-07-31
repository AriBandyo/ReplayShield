package com.aritro.replayshield.transfer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransferResponse(
        UUID id,
        UUID sourceAccountId,
        UUID destinationAccountId,
        BigDecimal amount,
        String currency,
        String reference,
        TransferStatus status,
        boolean replayed,
        Instant createdAt,
        Instant completedAt
) {
    public static TransferResponse from(Transfer transfer, boolean replayed) {
        return new TransferResponse(
                transfer.getId(),
                transfer.getSourceAccountId(),
                transfer.getDestinationAccountId(),
                transfer.getAmount(),
                transfer.getCurrency(),
                transfer.getReference(),
                transfer.getStatus(),
                replayed,
                transfer.getCreatedAt(),
                transfer.getCompletedAt()
        );
    }
}
