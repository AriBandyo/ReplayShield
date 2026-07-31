package com.aritro.replayshield.transfer;

import com.aritro.replayshield.account.Account;
import com.aritro.replayshield.account.AccountRepository;
import com.aritro.replayshield.error.IdempotencyConflictException;
import com.aritro.replayshield.error.InvalidTransferException;
import com.aritro.replayshield.error.ResourceNotFoundException;
import com.aritro.replayshield.ledger.LedgerEntry;
import com.aritro.replayshield.ledger.LedgerEntryRepository;
import com.aritro.replayshield.outbox.OutboxEvent;
import com.aritro.replayshield.outbox.OutboxEventRepository;
import com.aritro.replayshield.support.AdvisoryLock;
import com.aritro.replayshield.support.RequestFingerprint;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final AdvisoryLock advisoryLock;
    private final RequestFingerprint requestFingerprint;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public TransferService(
            AccountRepository accountRepository,
            TransferRepository transferRepository,
            LedgerEntryRepository ledgerEntryRepository,
            OutboxEventRepository outboxEventRepository,
            AdvisoryLock advisoryLock,
            RequestFingerprint requestFingerprint,
            ObjectMapper objectMapper
    ) {
        this(
                accountRepository,
                transferRepository,
                ledgerEntryRepository,
                outboxEventRepository,
                advisoryLock,
                requestFingerprint,
                objectMapper,
                Clock.systemUTC()
        );
    }

    TransferService(
            AccountRepository accountRepository,
            TransferRepository transferRepository,
            LedgerEntryRepository ledgerEntryRepository,
            OutboxEventRepository outboxEventRepository,
            AdvisoryLock advisoryLock,
            RequestFingerprint requestFingerprint,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.advisoryLock = advisoryLock;
        this.requestFingerprint = requestFingerprint;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public TransferResponse create(String idempotencyKey, TransferRequest request) {
        validateRequest(idempotencyKey, request);

        advisoryLock.acquireForIdempotencyKey(idempotencyKey);
        String fingerprint = requestFingerprint.sha256(request);

        return transferRepository.findByIdempotencyKey(idempotencyKey)
                .map(existing -> replay(existing, fingerprint, idempotencyKey))
                .orElseGet(() -> executeNewTransfer(idempotencyKey, fingerprint, request));
    }

    @Transactional(readOnly = true)
    public TransferResponse get(UUID id) {
        return transferRepository.findById(id)
                .map(transfer -> TransferResponse.from(transfer, false))
                .orElseThrow(() -> new ResourceNotFoundException("Transfer", id));
    }

    private TransferResponse executeNewTransfer(
            String idempotencyKey,
            String fingerprint,
            TransferRequest request
    ) {
        AccountPair accounts = lockAccountsInStableOrder(
                request.sourceAccountId(),
                request.destinationAccountId()
        );

        validateCurrencies(accounts.source(), accounts.destination(), request.normalizedCurrency());

        Instant now = Instant.now(clock);
        Transfer transfer = transferRepository.save(
                Transfer.pending(idempotencyKey, fingerprint, request, now)
        );

        accounts.source().debit(request.amount());
        accounts.destination().credit(request.amount());

        ledgerEntryRepository.saveAll(List.of(
                LedgerEntry.debit(
                        transfer.getId(),
                        accounts.source().getId(),
                        request.amount(),
                        request.normalizedCurrency(),
                        now
                ),
                LedgerEntry.credit(
                        transfer.getId(),
                        accounts.destination().getId(),
                        request.amount(),
                        request.normalizedCurrency(),
                        now
                )
        ));

        transfer.complete(now);
        outboxEventRepository.save(
                OutboxEvent.transferCompleted(transfer.getId(), eventPayload(transfer), now)
        );

        return TransferResponse.from(transfer, false);
    }

    private TransferResponse replay(Transfer existing, String fingerprint, String idempotencyKey) {
        if (!existing.getRequestHash().equals(fingerprint)) {
            throw new IdempotencyConflictException(idempotencyKey);
        }
        return TransferResponse.from(existing, true);
    }

    private AccountPair lockAccountsInStableOrder(UUID sourceId, UUID destinationId) {
        UUID firstId = sourceId.compareTo(destinationId) < 0 ? sourceId : destinationId;
        UUID secondId = sourceId.compareTo(destinationId) < 0 ? destinationId : sourceId;

        Account first = accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", firstId));
        Account second = accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", secondId));

        if (first.getId().equals(sourceId)) {
            return new AccountPair(first, second);
        }
        return new AccountPair(second, first);
    }

    private void validateRequest(String idempotencyKey, TransferRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new InvalidTransferException("Idempotency-Key header must contain 1 to 128 characters");
        }
        if (request.sourceAccountId().equals(request.destinationAccountId())) {
            throw new InvalidTransferException("Source and destination accounts must be different");
        }
    }

    private void validateCurrencies(Account source, Account destination, String requestedCurrency) {
        if (!source.getCurrency().equals(requestedCurrency)
                || !destination.getCurrency().equals(requestedCurrency)) {
            throw new InvalidTransferException(
                    "Transfer currency must match both account currencies"
            );
        }
    }

    private String eventPayload(Transfer transfer) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("transferId", transfer.getId());
        payload.put("sourceAccountId", transfer.getSourceAccountId());
        payload.put("destinationAccountId", transfer.getDestinationAccountId());
        payload.put("amount", transfer.getAmount());
        payload.put("currency", transfer.getCurrency());
        payload.put("status", transfer.getStatus());
        payload.put("completedAt", transfer.getCompletedAt());

        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize transfer event", exception);
        }
    }

    private record AccountPair(Account source, Account destination) {
    }
}
