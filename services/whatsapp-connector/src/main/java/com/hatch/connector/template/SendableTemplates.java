package com.hatch.connector.template;

import com.hatch.connector.account.BusinessAccounts;
import com.hatch.events.MessageSend;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

// Checks a template message.send against the workspace's synced copy before it goes to Meta: the template must be one of
// the number's business account's, approved, with a text header if any, and a value for each variable. Meta refuses the
// rest too, but after a round trip and with reasons an agent can't act on.
@Component
public class SendableTemplates {

    private static final String TEXT = "TEXT";
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{(\\d+)\\}\\}");

    private final TemplateRepository templates;
    private final BusinessAccounts businessAccounts;
    private final JsonMapper jsonMapper;

    SendableTemplates(TemplateRepository templates, BusinessAccounts businessAccounts, JsonMapper jsonMapper) {
        this.templates = templates;
        this.businessAccounts = businessAccounts;
        this.jsonMapper = jsonMapper;
    }

    // Must run inside WorkspaceScope. Throws TemplateNotSendableException with the reason.
    public void check(String phoneNumberId, MessageSend.Template request) {
        String wabaId = businessAccounts.of(phoneNumberId);
        String name = request.name();
        Template template = templates.findByWabaIdAndNameAndLanguage(wabaId, name, request.language()).orElseThrow(() -> new TemplateNotSendableException("The template “" + name + "” (" + request.language() + ") isn’t in this number’s WhatsApp Business Account. Sync the templates and pick it again."));
        if (!Template.APPROVED.equals(template.getStatus())) throw new TemplateNotSendableException("Only approved templates can be sent, and “" + name + "” is " + template.getStatus().toLowerCase() + ".");
        List<TemplateComponent> components = TemplateComponent.allOf(template, jsonMapper);
        TemplateComponent header = TemplateComponent.find(components, TemplateComponent.HEADER);
        if (header != null && !TEXT.equals(header.format())) throw new TemplateNotSendableException("The template “" + name + "” has " + mediaText(header.format()) + " at the top, which Hatch can’t send yet.");
        checkValues(name, "header", variablesIn(header), request.headerValues());
        checkValues(name, "body", variablesIn(TemplateComponent.find(components, TemplateComponent.BODY)), request.bodyValues());
    }

    private static void checkValues(String name, String part, int variables, List<String> values) {
        int given = values == null ? 0 : values.size();
        if (given != variables) throw new TemplateNotSendableException("The template “" + name + "” needs " + valuesText(variables) + " for its " + part + ", and got " + given + ".");
        if (given == 0) return;
        if (values.stream().anyMatch(String::isBlank)) throw new TemplateNotSendableException("The template “" + name + "” got an empty value for its " + part + ". Fill in every variable.");
    }

    private static String mediaText(String format) {
        return switch (format) {
            case "IMAGE" -> "an image";
            case "VIDEO" -> "a video";
            case "DOCUMENT" -> "a document";
            case "LOCATION" -> "a location";
            default -> "a " + format.toLowerCase() + " header";
        };
    }

    private static String valuesText(int count) {
        return count == 1 ? "1 value" : count + " values";
    }

    // {{1}} used twice is still one variable
    private static int variablesIn(TemplateComponent component) {
        if (component == null || component.text() == null) return 0;
        Set<String> numbers = new HashSet<>();
        Matcher variable = VARIABLE.matcher(component.text());
        while (variable.find()) numbers.add(variable.group(1));
        return numbers.size();
    }
}
