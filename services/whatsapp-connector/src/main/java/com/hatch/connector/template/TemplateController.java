package com.hatch.connector.template;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// The current workspace's WhatsApp templates, and "Sync now"
@RestController
@RequestMapping("/api/templates")
class TemplateController {

    private final TemplateService templates;
    private final TemplateSync templateSync;

    TemplateController(TemplateService templates, TemplateSync templateSync) {
        this.templates = templates;
        this.templateSync = templateSync;
    }

    @GetMapping
    List<TemplateDto> list() {
        return templates.list();
    }

    @PostMapping("/sync")
    TemplateSyncResult sync() {
        return templateSync.syncAll();
    }
}
