package com.aritro.replayshield.ledger;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    @Query("""
            select coalesce(sum(entry.signedAmount), 0)
            from LedgerEntry entry
            where entry.accountId = :accountId
            """)
    BigDecimal sumSignedAmountByAccountId(@Param("accountId") UUID accountId);

    long countByAccountId(UUID accountId);
}
