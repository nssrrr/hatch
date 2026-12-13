package com.hatch.simulator.template;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import com.hatch.simulator.business.Template;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

// Every pretend business's templates as they are now, starting from application.yml. Reviews and submissions change
// them, so they live here in memory, and a restart brings back the seeded ones.
@Component
public class Templates {

    // Digits like Meta's template IDs, well clear of the seeded ones
    private static final long FIRST_SUBMITTED_ID = 1240000000009001L;

    private final Businesses businesses;
    private final Map<String, List<Template>> byWabaId = new HashMap<>();
    private final AtomicLong nextId = new AtomicLong(FIRST_SUBMITTED_ID);

    Templates(Businesses businesses) {
        this.businesses = businesses;
        for (Business business : businesses.all()) byWabaId.put(business.wabaId(), new ArrayList<>(business.templates()));
    }

    public synchronized List<Template> of(Business business) {
        return List.copyOf(byWabaId.get(business.wabaId()));
    }

    public synchronized Optional<Template> find(Business business, String name, String language) {
        for (Template template : byWabaId.get(business.wabaId())) {
            if (template.name().equals(name) && template.language().equals(language)) return Optional.of(template);
        }
        return Optional.empty();
    }

    synchronized Business ownerOf(String templateId) {
        for (Business business : businesses.all()) {
            if (indexOf(byWabaId.get(business.wabaId()), templateId) >= 0) return business;
        }
        throw new IllegalArgumentException("No pretend business has a template with ID " + templateId);
    }

    synchronized Template changeStatus(Business owner, String templateId, String status, String rejectedReason) {
        List<Template> templates = byWabaId.get(owner.wabaId());
        int index = indexOf(templates, templateId);
        if (index < 0) throw new IllegalArgumentException(owner.name() + " has no template with ID " + templateId);
        Template changed = templates.get(index).withStatus(status, rejectedReason);
        templates.set(index, changed);
        return changed;
    }

    synchronized Template add(Business owner, String name, String language, String category, String body) {
        Template template = Template.submitted(String.valueOf(nextId.getAndIncrement()), name, language, category, body);
        byWabaId.get(owner.wabaId()).add(template);
        return template;
    }

    private static int indexOf(List<Template> templates, String templateId) {
        for (int index = 0; index < templates.size(); index++) {
            if (templates.get(index).id().equals(templateId)) return index;
        }
        return -1;
    }
}
