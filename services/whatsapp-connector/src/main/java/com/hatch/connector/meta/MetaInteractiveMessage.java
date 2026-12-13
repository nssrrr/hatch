package com.hatch.connector.meta;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.hatch.events.MessageSend;
import java.util.ArrayList;
import java.util.List;

// The interactive part of a message, as Meta's API takes it: the text, then up to three reply buttons ("button"), or a
// menu of rows behind one button ("list", in a single section). A tap comes back in the webhook with the choice's id.
public record MetaInteractiveMessage(String type, Body body, Action action) {

    public static MetaInteractiveMessage of(MessageSend.Interactive interactive, String text) {
        if ("list".equals(interactive.kind())) return new MetaInteractiveMessage("list", new Body(text), Action.list(interactive));
        if ("buttons".equals(interactive.kind())) return new MetaInteractiveMessage("button", new Body(text), Action.buttons(interactive));
        throw new IllegalArgumentException("Hatch doesn't know how to send interactive messages of kind " + interactive.kind());
    }

    public record Body(String text) {
    }

    // buttons for "button"; button (its label) and sections for "list"
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Action(List<Button> buttons, String button, List<Section> sections) {

        static Action buttons(MessageSend.Interactive interactive) {
            List<Button> buttons = new ArrayList<>();
            for (MessageSend.Interactive.Choice choice : interactive.choices()) buttons.add(new Button("reply", new Reply(choice.id(), choice.title())));
            return new Action(buttons, null, null);
        }

        static Action list(MessageSend.Interactive interactive) {
            List<Row> rows = new ArrayList<>();
            for (MessageSend.Interactive.Choice choice : interactive.choices()) rows.add(new Row(choice.id(), choice.title(), choice.description()));
            return new Action(null, interactive.buttonLabel(), List.of(new Section(rows)));
        }
    }

    public record Button(String type, Reply reply) {
    }

    public record Reply(String id, String title) {
    }

    public record Section(List<Row> rows) {
    }

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record Row(String id, String title, String description) {
    }
}
