package com.hatch.simulator.phone;

// One choice under an interactive message the business sent: a reply button, or a row of a list (which can have a
// description). Tapping it sends Meta's button_reply or list_reply with its id.
public record MessageChoice(String id, String title, String description) {
}
