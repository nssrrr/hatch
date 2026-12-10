package com.hatch.engine.run;

import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MessageTextTests {

    @Test
    void fillsInTheContactsName() {
        assertThat(MessageText.render("Hi {{contact.name}}! Bye {{contact.name}}.", "Sam", "447700900123", Map.of())).isEqualTo("Hi Sam! Bye Sam.");
    }

    @Test
    void callsAContactWithoutANameThere() {
        assertThat(MessageText.render("Hi {{contact.name}}!", "  ", "447700900123", Map.of())).isEqualTo("Hi there!");
    }

    @Test
    void fillsInTheContactsPhoneNumber() {
        assertThat(MessageText.render("We'll call {{contact.phone}}.", "Sam", "447700900123", Map.of())).isEqualTo("We'll call +447700900123.");
    }

    @Test
    void fillsInTheRunsVariables() {
        assertThat(MessageText.render("Nice to meet you, {{vars.name}}! A table for {{vars.guests}}?", "Sam", "447700900123", Map.of("name", "Sam Smith", "guests", "4"))).isEqualTo("Nice to meet you, Sam Smith! A table for 4?");
    }

    @Test
    void leavesAVariableTheRunHasntKeptEmpty() {
        assertThat(MessageText.render("Order [{{vars.orderId}}] is ready.", "Sam", "447700900123", Map.of())).isEqualTo("Order [] is ready.");
    }

    @Test
    void keepsDollarsAndBackslashesInAVariableAsTyped() {
        assertThat(MessageText.render("You said: {{vars.answer}}", "Sam", "447700900123", Map.of("answer", "$1 or C:\\menu"))).isEqualTo("You said: $1 or C:\\menu");
    }

    @Test
    void leavesOtherPlaceholdersAsTheyAre() {
        assertThat(MessageText.render("Order {{order.id}} is ready.", "Sam", "447700900123", Map.of())).isEqualTo("Order {{order.id}} is ready.");
    }
}
