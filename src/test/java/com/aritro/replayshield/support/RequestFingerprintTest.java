package com.aritro.replayshield.support;

import com.aritro.replayshield.transfer.TransferRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RequestFingerprintTest {

    private final RequestFingerprint fingerprint = new RequestFingerprint();

    @Test
    void normalizesCurrencyAmountAndReferenceBeforeHashing() {
        UUID source = UUID.randomUUID();
        UUID destination = UUID.randomUUID();

        TransferRequest first = new TransferRequest(
                source,
                destination,
                new BigDecimal("25.00"),
                "cad",
                "  Invoice 42 "
        );
        TransferRequest second = new TransferRequest(
                source,
                destination,
                new BigDecimal("25.0"),
                "CAD",
                "Invoice 42"
        );

        assertThat(fingerprint.sha256(first)).isEqualTo(fingerprint.sha256(second));
    }

    @Test
    void producesDifferentHashWhenAmountChanges() {
        UUID source = UUID.randomUUID();
        UUID destination = UUID.randomUUID();

        TransferRequest first = new TransferRequest(
                source, destination, new BigDecimal("25.00"), "CAD", "Invoice 42"
        );
        TransferRequest second = new TransferRequest(
                source, destination, new BigDecimal("26.00"), "CAD", "Invoice 42"
        );

        assertThat(fingerprint.sha256(first)).isNotEqualTo(fingerprint.sha256(second));
    }
}
