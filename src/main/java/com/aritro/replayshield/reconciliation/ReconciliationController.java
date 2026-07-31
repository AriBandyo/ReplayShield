package com.aritro.replayshield.reconciliation;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reconciliation")
public class ReconciliationController {

    private final ReconciliationService reconciliationService;

    public ReconciliationController(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @GetMapping("/accounts/{accountId}")
    public ReconciliationResponse reconcile(@PathVariable UUID accountId) {
        return reconciliationService.reconcile(accountId);
    }
}
