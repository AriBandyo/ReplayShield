package com.aritro.replayshield.support;

import com.aritro.replayshield.transfer.TransferRequest;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@Component
public class RequestFingerprint {

    public String sha256(TransferRequest request) {
        String canonical = String.join("|",
                request.sourceAccountId().toString(),
                request.destinationAccountId().toString(),
                request.amount().stripTrailingZeros().toPlainString(),
                request.normalizedCurrency(),
                request.normalizedReference()
        );

        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
