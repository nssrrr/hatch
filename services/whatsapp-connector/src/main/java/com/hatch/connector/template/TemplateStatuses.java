package com.hatch.connector.template;

import com.hatch.connector.account.NumberOwners;
import com.hatch.connector.tenancy.WorkspaceScope;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

// Applies Meta's template status webhooks to the stored templates. Webhooks carry no workspace, and numbers of one
// business account can sit in several workspaces, so each of them is updated, in its own scope and transaction.
// A duplicate changes nothing it hasn't already changed.
@Service
public class TemplateStatuses {

    private static final Logger log = LoggerFactory.getLogger(TemplateStatuses.class);
    // A quality warning, not a status: a flagged template can still be sent. Hatch doesn't show quality yet.
    private static final String FLAGGED = "FLAGGED";

    private final NumberOwners numberOwners;
    private final TemplateRepository templates;
    private final TransactionTemplate transaction;

    TemplateStatuses(NumberOwners numberOwners, TemplateRepository templates, TransactionTemplate transaction) {
        this.numberOwners = numberOwners;
        this.templates = templates;
        this.transaction = transaction;
    }

    public void update(TemplateStatusUpdate update) {
        if (FLAGGED.equals(update.status())) {
            log.info("Skipped FLAGGED for template {}: Hatch doesn't show template quality yet", update.metaTemplateId());
            return;
        }
        List<UUID> workspaceIds = numberOwners.workspacesOfBusinessAccount(update.wabaId());
        if (workspaceIds.isEmpty()) {
            log.warn("Dropped status {} of template {}: no workspace has a number from WhatsApp Business Account {}", update.status(), update.metaTemplateId(), update.wabaId());
            return;
        }
        for (UUID workspaceId : workspaceIds) updateIn(workspaceId, update);
    }

    private void updateIn(UUID workspaceId, TemplateStatusUpdate update) {
        WorkspaceScope.run(workspaceId, () -> transaction.executeWithoutResult((transactionStatus) -> apply(workspaceId, update)));
    }

    // A template that isn't stored yet (new in WhatsApp Manager) is left to the next sync, which brings it in as it is
    private void apply(UUID workspaceId, TemplateStatusUpdate update) {
        Optional<Template> template = templates.findByMetaTemplateId(update.metaTemplateId());
        if (template.isEmpty()) {
            log.info("Skipped status {} of template {} in workspace {}: it isn't synced there yet", update.status(), update.metaTemplateId(), workspaceId);
            return;
        }
        if (!template.get().changeStatus(update.status(), update.rejectedReason(), update.at())) {
            log.info("Ignored status {} of template {} in workspace {}: Meta already reported a later change", update.status(), update.metaTemplateId(), workspaceId);
            return;
        }
        log.info("Template {} ({}) is now {} in workspace {}", template.get().getName(), update.metaTemplateId(), update.status(), workspaceId);
    }
}
