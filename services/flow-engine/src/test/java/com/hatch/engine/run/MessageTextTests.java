package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MessageTextTests {

    @Test
    void fillsInTheContactsName() {
        assertThat(MessageText.render("Hi {{contact.name}}! Bye {{contact.name}}.", "Sam", "447700900123")).isEqualTo("Hi Sam! Bye Sam.");
    }

    @Test
    void callsAContactWithoutANameThere() {
        assertThat(MessageText.render("Hi {{contact.name}}!", "  ", "447700900123")).isEqualTo("Hi there!");
    }

    @Test
    void fillsInTheContactsPhoneNumber() {
        assertThat(MessageText.render("We'll call {{contact.phone}}.", "Sam", "447700900123")).isEqualTo("We'll call +447700900123.");
    }

    @Test
    void leavesOtherPlaceholdersAsTheyAre() {
        assertThat(MessageText.render("Order {{vars.orderId}} is ready.", "Sam", "447700900123")).isEqualTo("Order {{vars.orderId}} is ready.");
    }
}
