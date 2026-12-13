package com.hatch.simulator.graph;

import com.hatch.simulator.phone.MessageChoice;
import java.util.ArrayList;
import java.util.List;

// POST /{phone-number-id}/messages, as Hatch sends it: a text, a template with a text parameter for each variable, or
// an interactive message with reply buttons or a list. Other types come when Hatch sends them.
record OutgoingMessage(String messagingProduct, String recipientType, String to, String type, Text text, TemplateMessage template, InteractiveMessage interactive) {

    private static final int MAX_TEXT_LENGTH = 4096;
    private static final int MAX_BODY_LENGTH = 1024;
    private static final int MAX_BUTTONS = 3;
    private static final int MAX_BUTTON_TITLE_LENGTH = 20;
    private static final int MAX_ROWS = 10;
    private static final int MAX_ROW_TITLE_LENGTH = 24;
    private static final int MAX_ROW_DESCRIPTION_LENGTH = 72;
    private static final int MAX_LIST_BUTTON_LENGTH = 20;

    // Refused the way Meta refuses a request with a missing or wrong parameter
    void check() {
        if (!"whatsapp".equals(messagingProduct)) throw GraphException.invalidParameter("(#100) The parameter messaging_product is required.");
        if (to == null || to.isBlank()) throw GraphException.invalidParameter("(#100) The parameter to is required.");
        if ("template".equals(type)) {
            checkTemplate();
            return;
        }
        if ("interactive".equals(type)) {
            checkInteractive();
            return;
        }
        if (!"text".equals(type)) throw GraphException.invalidParameter("(#100) The simulator only sends text, template and interactive messages so far, not " + type + ".");
        if (text == null || text.body() == null || text.body().isBlank()) throw GraphException.invalidParameter("(#100) The parameter text['body'] is required.");
        if (text.body().length() > MAX_TEXT_LENGTH) throw GraphException.invalidParameter("(#100) Param text['body'] must be at most 4096 characters long.");
    }

    private void checkTemplate() {
        if (template == null || template.name() == null || template.name().isBlank()) throw GraphException.invalidParameter("(#100) The parameter template['name'] is required.");
        if (template.language() == null || template.language().code() == null) throw GraphException.invalidParameter("(#100) The parameter template['language'] is required.");
    }

    // Meta's limits for reply buttons and lists, with its wording
    private void checkInteractive() {
        boolean known = interactive != null && ("button".equals(interactive.type()) || "list".equals(interactive.type()));
        if (!known) throw GraphException.invalidParameter("(#100) The simulator only sends interactive messages of type button or list so far.");
        if (interactive.body() == null || interactive.body().text() == null || interactive.body().text().isBlank()) throw GraphException.invalidParameter("(#100) The parameter interactive['body']['text'] is required.");
        if (interactive.body().text().length() > MAX_BODY_LENGTH) throw GraphException.invalidParameter("(#100) Param interactive['body']['text'] must be at most 1024 characters long.");
        if (interactive.action() == null) throw GraphException.invalidParameter("(#100) The parameter interactive['action'] is required.");
        if ("list".equals(interactive.type())) {
            checkList();
            return;
        }
        List<Button> buttons = interactive.action().buttons();
        if (buttons.isEmpty() || buttons.size() > MAX_BUTTONS) throw GraphException.invalidParameter("(#100) Param interactive['action']['buttons'] must have between 1 and 3 buttons.");
        for (Button button : buttons) checkButton(button);
    }

    private static void checkButton(Button button) {
        String title = button.reply() == null ? null : button.reply().title();
        if (title == null || title.isBlank()) throw GraphException.invalidParameter("(#100) The parameter interactive['action']['buttons'][0]['reply']['title'] is required.");
        if (title.length() > MAX_BUTTON_TITLE_LENGTH) throw GraphException.invalidParameter("(#100) Param interactive['action']['buttons'][0]['reply']['title'] must be at most 20 characters long.");
        if (button.reply().id() == null || button.reply().id().isBlank()) throw GraphException.invalidParameter("(#100) The parameter interactive['action']['buttons'][0]['reply']['id'] is required.");
    }

    private void checkList() {
        String button = interactive.action().button();
        if (button == null || button.isBlank()) throw GraphException.invalidParameter("(#100) The parameter interactive['action']['button'] is required.");
        if (button.length() > MAX_LIST_BUTTON_LENGTH) throw GraphException.invalidParameter("(#100) Param interactive['action']['button'] must be at most 20 characters long.");
        List<Row> rows = rowsOf(interactive.action());
        if (rows.isEmpty() || rows.size() > MAX_ROWS) throw GraphException.invalidParameter("(#100) Param interactive['action']['sections'] must have between 1 and 10 rows in total.");
        for (Row row : rows) checkRow(row);
    }

    private static void checkRow(Row row) {
        if (row.title() == null || row.title().isBlank()) throw GraphException.invalidParameter("(#100) The parameter interactive['action']['sections'][0]['rows'][0]['title'] is required.");
        if (row.title().length() > MAX_ROW_TITLE_LENGTH) throw GraphException.invalidParameter("(#100) Param interactive['action']['sections'][0]['rows'][0]['title'] must be at most 24 characters long.");
        if (row.description() != null && row.description().length() > MAX_ROW_DESCRIPTION_LENGTH) throw GraphException.invalidParameter("(#100) Param interactive['action']['sections'][0]['rows'][0]['description'] must be at most 72 characters long.");
        if (row.id() == null || row.id().isBlank()) throw GraphException.invalidParameter("(#100) The parameter interactive['action']['sections'][0]['rows'][0]['id'] is required.");
    }

    // Every row of every section, in order
    private static List<Row> rowsOf(Action action) {
        List<Row> rows = new ArrayList<>();
        for (Section section : action.sections()) rows.addAll(section.rows());
        return rows;
    }

    // The reply buttons or the list's rows, as the phone shows them
    List<MessageChoice> choices() {
        return "list".equals(interactive.type()) ? rowChoices() : buttonChoices();
    }

    private List<MessageChoice> rowChoices() {
        List<MessageChoice> choices = new ArrayList<>();
        for (Row row : rowsOf(interactive.action())) choices.add(new MessageChoice(row.id(), row.title(), row.description()));
        return choices;
    }

    private List<MessageChoice> buttonChoices() {
        List<MessageChoice> choices = new ArrayList<>();
        for (Button button : interactive.action().buttons()) choices.add(new MessageChoice(button.reply().id(), button.reply().title(), null));
        return choices;
    }

    // The label of the button that opens a list, or null for reply buttons
    String listButton() {
        return "list".equals(interactive.type()) ? interactive.action().button() : null;
    }

    record Text(String body, Boolean previewUrl) {
    }

    record InteractiveMessage(String type, Body body, Action action) {
    }

    record Body(String text) {
    }

    // buttons for reply buttons; button (the label) and sections for a list
    record Action(List<Button> buttons, String button, List<Section> sections) {

        Action {
            buttons = buttons == null ? List.of() : buttons;
            sections = sections == null ? List.of() : sections;
        }
    }

    record Section(String title, List<Row> rows) {

        Section {
            rows = rows == null ? List.of() : rows;
        }
    }

    record Row(String id, String title, String description) {
    }

    record Button(String type, Reply reply) {
    }

    record Reply(String id, String title) {
    }

    record TemplateMessage(String name, Language language, List<Component> components) {

        TemplateMessage {
            components = components == null ? List.of() : components;
        }
    }

    record Language(String code) {
    }

    // header or body, with one parameter per variable, in order
    record Component(String type, List<Parameter> parameters) {

        Component {
            parameters = parameters == null ? List.of() : parameters;
        }
    }

    record Parameter(String type, String text) {
    }
}
