package com.hatch.engine.run;

import com.hatch.engine.tenancy.WorkspaceScope;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// Wakes the runs whose Delay is over, so a delay can end up to one round late. A database poll rather than delayed
// RabbitMQ messages or an in-memory timer: it needs no broker plugin and survives a restart (012's plan).
@Component
class DueRuns {

    private static final Logger log = LoggerFactory.getLogger(DueRuns.class);

    private final FlowRunRepository runs;
    private final FlowRunner runner;
    private final TransactionTemplate transactions;

    DueRuns(FlowRunRepository runs, FlowRunner runner, PlatformTransactionManager transactionManager) {
        this.runs = runs;
        this.runner = runner;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${hatch.engine.wake-every:15s}")
    void wakeDueRuns() {
        Instant now = Instant.now();
        for (UUID workspaceId : runs.findWorkspaceIdsWithDueRunsAcrossWorkspaces(now)) WorkspaceScope.run(workspaceId, () -> wakeDueRunsInWorkspace(now));
    }

    private void wakeDueRunsInWorkspace(Instant now) {
        for (UUID runId : runs.findIdsOfDueRuns(now)) wakeOnItsOwn(runId, now);
    }

    // Each run in its own transaction: one that can't wake must not keep the others asleep. It stays due, so the next
    // round tries it again, and the error is logged every time until someone looks.
    private void wakeOnItsOwn(UUID runId, Instant now) {
        try {
            transactions.executeWithoutResult(status -> wake(runId, now));
        } catch (RuntimeException failure) {
            log.error("Couldn't wake run {}; the next round tries again", runId, failure);
        }
    }

    // Locked and checked again: a second instance may have woken it, or a takeover or turning the bot off cancelled it
    private void wake(UUID runId, Instant now) {
        FlowRun run = runs.findWithLockById(runId).orElseThrow(() -> new IllegalStateException("No run " + runId + " to wake"));
        if (!run.isDueAt(now)) return;
        log.info("Run {} wakes from step {}", runId, run.getWaitingNodeId());
        runner.wake(run);
    }
}
