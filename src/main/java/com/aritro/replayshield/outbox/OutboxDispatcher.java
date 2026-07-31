package com.aritro.replayshield.outbox;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Component
public class OutboxDispatcher {

    private final OutboxEventRepository outboxEventRepository;
    private final DomainEventPublisher domainEventPublisher;
    private final int batchSize;
    private final int maxAttempts;
    private final Clock clock;

    public OutboxDispatcher(
            OutboxEventRepository outboxEventRepository,
            DomainEventPublisher domainEventPublisher,
            @Value("${replayshield.outbox.batch-size:50}") int batchSize,
            @Value("${replayshield.outbox.max-attempts:5}") int maxAttempts
    ) {
        this(
                outboxEventRepository,
                domainEventPublisher,
                batchSize,
                maxAttempts,
                Clock.systemUTC()
        );
    }

    OutboxDispatcher(
            OutboxEventRepository outboxEventRepository,
            DomainEventPublisher domainEventPublisher,
            int batchSize,
            int maxAttempts,
            Clock clock
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.domainEventPublisher = domainEventPublisher;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${replayshield.outbox.fixed-delay-ms:2000}")
    @Transactional
    public void dispatch() {
        List<OutboxEvent> events = outboxEventRepository.lockPendingBatch(batchSize);
        for (OutboxEvent event : events) {
            try {
                domainEventPublisher.publish(event.getEventType(), event.getPayload());
                event.markPublished(Instant.now(clock));
            } catch (RuntimeException exception) {
                event.markPublishFailure(exception.getMessage(), maxAttempts);
            }
        }
    }
}
