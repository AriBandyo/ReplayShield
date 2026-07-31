package com.aritro.replayshield.transfer;

import com.aritro.replayshield.account.Account;
import com.aritro.replayshield.account.AccountRepository;
import com.aritro.replayshield.error.IdempotencyConflictException;
import com.aritro.replayshield.ledger.LedgerEntryRepository;
import com.aritro.replayshield.outbox.OutboxEventRepository;
import com.aritro.replayshield.support.AdvisoryLock;
import com.aritro.replayshield.support.RequestFingerprint;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TransferServiceTest {

    private AccountRepository accountRepository;
    private TransferRepository transferRepository;
    private LedgerEntryRepository ledgerEntryRepository;
    private OutboxEventRepository outboxEventRepository;
    private AdvisoryLock advisoryLock;
    private RequestFingerprint fingerprint;
    private TransferService service;

    @BeforeEach
    void setUp() {
        accountRepository = mock(AccountRepository.class);
        transferRepository = mock(TransferRepository.class);
        ledgerEntryRepository = mock(LedgerEntryRepository.class);
        outboxEventRepository = mock(OutboxEventRepository.class);
        advisoryLock = mock(AdvisoryLock.class);
        fingerprint = new RequestFingerprint();

        service = new TransferService(
                accountRepository,
                transferRepository,
                ledgerEntryRepository,
                outboxEventRepository,
                advisoryLock,
                fingerprint,
                new ObjectMapper().findAndRegisterModules(),
                Clock.fixed(Instant.parse("2026-07-29T12:00:00Z"), ZoneOffset.UTC)
        );
    }

    @Test
    void returnsOriginalTransferForAValidReplay() {
        TransferRequest request = request();
        String key = "payment-42";
        Transfer existing = Transfer.pending(
                key,
                fingerprint.sha256(request),
                request,
                Instant.parse("2026-07-29T11:59:00Z")
        );
        existing.complete(Instant.parse("2026-07-29T11:59:01Z"));

        when(transferRepository.findByIdempotencyKey(key)).thenReturn(Optional.of(existing));

        TransferResponse response = service.create(key, request);

        assertThat(response.replayed()).isTrue();
        assertThat(response.id()).isEqualTo(existing.getId());
        verify(advisoryLock).acquireForIdempotencyKey(key);
        verifyNoInteractions(accountRepository, ledgerEntryRepository, outboxEventRepository);
    }

    @Test
    void rejectsReuseOfAnIdempotencyKeyWithDifferentPayload() {
        TransferRequest original = request();
        TransferRequest changed = new TransferRequest(
                original.sourceAccountId(),
                original.destinationAccountId(),
                new BigDecimal("71.00"),
                "CAD",
                original.reference()
        );
        String key = "payment-42";
        Transfer existing = Transfer.pending(
                key,
                fingerprint.sha256(original),
                original,
                Instant.parse("2026-07-29T11:59:00Z")
        );

        when(transferRepository.findByIdempotencyKey(key)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.create(key, changed))
                .isInstanceOf(IdempotencyConflictException.class);
    }

    @Test
    void postsBalancedLedgerEntriesAndCompletesTheTransfer() {
        TransferRequest request = request();
        String key = "payment-43";
        Instant now = Instant.parse("2026-07-29T12:00:00Z");

        Account source = Account.open("10000001", "CAD", new BigDecimal("500.00"), now);
        Account destination = Account.open("10000002", "CAD", new BigDecimal("100.00"), now);

        UUID firstId = request.sourceAccountId().compareTo(request.destinationAccountId()) < 0
                ? request.sourceAccountId() : request.destinationAccountId();
        UUID secondId = firstId.equals(request.sourceAccountId())
                ? request.destinationAccountId() : request.sourceAccountId();

        Account first = firstId.equals(request.sourceAccountId()) ? source : destination;
        Account second = secondId.equals(request.sourceAccountId()) ? source : destination;

        // Replace generated IDs through repository lookup mapping by using a request built from entity IDs.
        request = new TransferRequest(
                source.getId(),
                destination.getId(),
                new BigDecimal("70.00"),
                "CAD",
                "Rent split"
        );
        firstId = request.sourceAccountId().compareTo(request.destinationAccountId()) < 0
                ? request.sourceAccountId() : request.destinationAccountId();
        secondId = firstId.equals(request.sourceAccountId())
                ? request.destinationAccountId() : request.sourceAccountId();
        first = firstId.equals(request.sourceAccountId()) ? source : destination;
        second = secondId.equals(request.sourceAccountId()) ? source : destination;

        when(transferRepository.findByIdempotencyKey(key)).thenReturn(Optional.empty());
        when(accountRepository.findByIdForUpdate(firstId)).thenReturn(Optional.of(first));
        when(accountRepository.findByIdForUpdate(secondId)).thenReturn(Optional.of(second));
        when(transferRepository.save(any(Transfer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TransferResponse response = service.create(key, request);

        assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
        assertThat(response.replayed()).isFalse();
        assertThat(source.getBalance()).isEqualByComparingTo("430.00");
        assertThat(destination.getBalance()).isEqualByComparingTo("170.00");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<?>> ledgerCaptor = ArgumentCaptor.forClass(List.class);
        verify(ledgerEntryRepository).saveAll(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue()).hasSize(2);
        verify(outboxEventRepository).save(any());
    }

    private TransferRequest request() {
        return new TransferRequest(
                UUID.randomUUID(),
                UUID.randomUUID(),
                new BigDecimal("70.00"),
                "CAD",
                "Rent split"
        );
    }
}
