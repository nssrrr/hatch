package com.hatch.connector.template;

import com.hatch.connector.account.AccessTokens;
import com.hatch.connector.account.NumberConnected;
import com.hatch.connector.meta.MetaGraphClient;
import com.hatch.connector.meta.MetaRejectedException;
import com.hatch.connector.meta.MetaTemplate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// The workspace's templates: listed from our copy, and synced from Meta for every business account the workspace has a
// number from, on request and when a number is connected. Must run inside the workspace (a web request carries it).
@Service
class TemplateService {

    private static final Logger log = LoggerFactory.getLogger(TemplateService.class);

    private final TemplateRepository templates;
    private final AccessTokens accessTokens;
    private final MetaGraphClient meta;
    private final TransactionTemplate transaction;
    private final JsonMapper jsonMapper;

    TemplateService(TemplateRepository templates, AccessTokens accessTokens, MetaGraphClient meta, TransactionTemplate transaction, JsonMapper jsonMapper) {
        this.templates = templates;
        this.accessTokens = accessTokens;
        this.meta = meta;
        this.transaction = transaction;
        this.jsonMapper = jsonMapper;
    }

    List<TemplateDto> list() {
        List<TemplateDto> all = new ArrayList<>();
        for (Template template : templates.findAllByOrderByNameAscLanguageAsc()) all.add(TemplateDto.from(template, componentsOf(template)));
        return all;
    }

    // Each business account is read from Meta first, outside any transaction, so a slow Meta never holds a database
    // connection; then stored in one transaction. A refusal stops the sync there: accounts synced before it stay synced.
    TemplateSyncResult syncAll() {
        TemplateSyncResult total = TemplateSyncResult.NOTHING;
        for (Map.Entry<String, String> account : accessTokens.byBusinessAccount().entrySet()) {
            total = total.plus(sync(account.getKey(), account.getValue()));
        }
        return total;
    }

    // Runs inside the connect request, so the Templates page isn't empty until the first sync. The number is connected
    // whatever Meta says here, so a failure doesn't undo it: it's logged, and the next sync shows the user why.
    @EventListener
    void syncNewlyConnected(NumberConnected connected) {
        String accessToken = accessTokens.byBusinessAccount().get(connected.wabaId());
        try {
            sync(connected.wabaId(), accessToken);
        } catch (TemplateSyncRefusedException | RestClientException failed) {
            log.warn("Connected a number of WhatsApp Business Account {}, but couldn't sync its templates", connected.wabaId(), failed);
        }
    }

    private TemplateSyncResult sync(String wabaId, String accessToken) {
        List<MetaTemplate> fromMeta = read(wabaId, accessToken);
        TemplateSyncResult result = transaction.execute((status) -> store(wabaId, fromMeta));
        log.info("Synced {} templates of WhatsApp Business Account {}: {}", fromMeta.size(), wabaId, result);
        return result;
    }

    private List<MetaTemplate> read(String wabaId, String accessToken) {
        try {
            return meta.listTemplates(wabaId, accessToken);
        } catch (MetaRejectedException refused) {
            throw new TemplateSyncRefusedException(wabaId, refused);
        }
    }

    // Matched by Meta's template ID: new ones are added, listed ones updated, and the ones Meta no longer lists (deleted
    // in WhatsApp Manager) removed
    private TemplateSyncResult store(String wabaId, List<MetaTemplate> fromMeta) {
        Map<String, Template> notListed = byMetaId(templates.findAllByWabaId(wabaId));
        Instant now = Instant.now();
        TemplateSyncResult result = TemplateSyncResult.NOTHING;
        for (MetaTemplate template : fromMeta) {
            result = result.plus(storeOne(wabaId, template, notListed.remove(template.id()), now));
        }
        templates.deleteAll(notListed.values());
        return result.plus(TemplateSyncResult.removed(notListed.size()));
    }

    private TemplateSyncResult storeOne(String wabaId, MetaTemplate template, Template stored, Instant now) {
        String components = jsonMapper.writeValueAsString(template.components());
        if (stored == null) {
            templates.save(Template.fromMeta(wabaId, template, components, now));
            return TemplateSyncResult.ADDED_ONE;
        }
        boolean changed = stored.differsFrom(template) || !sameComponents(stored, template.components());
        stored.syncedFrom(template, components, now);
        return changed ? TemplateSyncResult.UPDATED_ONE : TemplateSyncResult.NOTHING;
    }

    // Postgres hands JSONB back normalised (keys reordered, spaces dropped), so the text never matches what Meta sent:
    // compare the JSON trees instead
    private boolean sameComponents(Template stored, JsonNode fromMeta) {
        return jsonMapper.readTree(stored.getComponents()).equals(fromMeta);
    }

    private List<TemplateComponent> componentsOf(Template template) {
        return List.of(jsonMapper.readValue(template.getComponents(), TemplateComponent[].class));
    }

    private static Map<String, Template> byMetaId(List<Template> stored) {
        Map<String, Template> byId = new HashMap<>();
        for (Template template : stored) byId.put(template.getMetaTemplateId(), template);
        return byId;
    }
}
