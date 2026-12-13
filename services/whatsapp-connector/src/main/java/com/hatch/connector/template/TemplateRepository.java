package com.hatch.connector.template;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Workspace-scoped by @TenantId: only sees the current workspace's templates
interface TemplateRepository extends JpaRepository<Template, UUID> {

    List<Template> findAllByOrderByNameAscLanguageAsc();

    List<Template> findAllByWabaId(String wabaId);

    Optional<Template> findByMetaTemplateId(String metaTemplateId);

    // Meta allows one template per name and language in a business account
    Optional<Template> findByWabaIdAndNameAndLanguage(String wabaId, String name, String language);
}
