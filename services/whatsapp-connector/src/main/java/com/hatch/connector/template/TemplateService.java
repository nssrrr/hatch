package com.hatch.connector.template;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

// The workspace's templates, listed from our copy. TemplateSync keeps the copy in step with Meta.
@Service
class TemplateService {

    private final TemplateRepository templates;
    private final JsonMapper jsonMapper;

    TemplateService(TemplateRepository templates, JsonMapper jsonMapper) {
        this.templates = templates;
        this.jsonMapper = jsonMapper;
    }

    List<TemplateDto> list() {
        List<TemplateDto> all = new ArrayList<>();
        for (Template template : templates.findAllByOrderByNameAscLanguageAsc()) all.add(TemplateDto.from(template, TemplateComponent.allOf(template, jsonMapper)));
        return all;
    }
}
