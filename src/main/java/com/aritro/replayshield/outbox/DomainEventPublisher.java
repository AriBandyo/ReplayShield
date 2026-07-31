package com.aritro.replayshield.outbox;

public interface DomainEventPublisher {
    void publish(String eventType, String payload);
}
