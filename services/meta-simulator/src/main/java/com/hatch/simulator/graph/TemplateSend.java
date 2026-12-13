package com.hatch.simulator.graph;

import com.hatch.simulator.business.Template;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// A template message checked against the business's template the way Meta checks it, and filled in for the phone:
// header, body and footer, each variable replaced by its parameter
final class TemplateSend {

    private static final String APPROVED = "APPROVED";
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{(\\d+)\\}\\}");

    private TemplateSend() {
    }

    // Meta says a template that isn't approved, in that language, doesn't exist, except a paused or disabled one
    static String textOf(Template stored, OutgoingMessage.TemplateMessage sent) {
        if ("PAUSED".equals(stored.status())) throw GraphException.templateRefused(132015, "(#132015) Template is Paused");
        if ("DISABLED".equals(stored.status())) throw GraphException.templateRefused(132016, "(#132016) Template is disabled");
        if (!APPROVED.equals(stored.status())) throw doesNotExist();
        StringJoiner text = new StringJoiner("\n\n");
        for (Template.Component component : stored.components()) {
            String part = partOf(component, sent);
            if (part != null) text.add(part);
        }
        return text.toString();
    }

    // Only once textOf has checked the template
    static List<String> quickRepliesOf(Template stored) {
        List<String> quickReplies = new ArrayList<>();
        for (Template.Component component : stored.components()) quickReplies.addAll(quickRepliesIn(component));
        return quickReplies;
    }

    private static List<String> quickRepliesIn(Template.Component component) {
        if (!"BUTTONS".equals(component.type()) || component.buttons() == null) return List.of();
        List<String> texts = new ArrayList<>();
        for (Template.Button button : component.buttons()) {
            if (!"QUICK_REPLY".equals(button.type())) continue;
            texts.add(button.text());
        }
        return texts;
    }

    private static String partOf(Template.Component component, OutgoingMessage.TemplateMessage sent) {
        List<OutgoingMessage.Parameter> parameters = parametersFor(component.type(), sent);
        if ("HEADER".equals(component.type())) return headerOf(component, parameters);
        if ("BODY".equals(component.type())) return filledIn(component.text(), parameters);
        if ("FOOTER".equals(component.type())) return component.text();
        return null;
    }

    // A media header takes its file as its one parameter; the phone shows it as a label
    private static String headerOf(Template.Component header, List<OutgoingMessage.Parameter> parameters) {
        if ("TEXT".equals(header.format())) return filledIn(header.text(), parameters);
        if (parameters.size() != 1) throw wrongParameterCount();
        return "[" + header.format().toLowerCase() + "]";
    }

    private static String filledIn(String text, List<OutgoingMessage.Parameter> parameters) {
        if (variablesIn(text) != parameters.size()) throw wrongParameterCount();
        String filled = text;
        for (int index = 0; index < parameters.size(); index++) filled = filled.replace("{{" + (index + 1) + "}}", parameters.get(index).text());
        return filled;
    }

    private static int variablesIn(String text) {
        TreeSet<String> numbers = new TreeSet<>();
        Matcher variable = VARIABLE.matcher(text);
        while (variable.find()) numbers.add(variable.group(1));
        return numbers.size();
    }

    private static List<OutgoingMessage.Parameter> parametersFor(String componentType, OutgoingMessage.TemplateMessage sent) {
        for (OutgoingMessage.Component component : sent.components()) {
            if (component.type().equalsIgnoreCase(componentType)) return component.parameters();
        }
        return List.of();
    }

    static GraphException doesNotExist() {
        return GraphException.templateRefused(132001, "(#132001) Template name does not exist in the translation");
    }

    private static GraphException wrongParameterCount() {
        return GraphException.templateRefused(132000, "(#132000) Number of parameters does not match the expected number of params");
    }
}
