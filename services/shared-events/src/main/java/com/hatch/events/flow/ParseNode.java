package com.hatch.events.flow;

// Looks for one kind of value in the run's variable called source, and keeps what it finds under variable (which can be
// source itself). Outputs: found, and notFound, which leaves variable as it was.
//   NUMBER: the first number, read with "," between thousands: "we'll be 4" is 4, "1,200" is 1200, "2.5" is 2.5
//   EMAIL: the first email address
//   YES_NO: the first word that means yes (yes, y, yeah, yep, yup, sure, ok, okay) or no (no, n, nope, nah), kept as yes or
//   no. Whole words only. A "not" before either makes it unclear ("not sure"), so it isn't found.
public record ParseNode(String id, Position position, String source, Kind kind, String variable) implements FlowNode {

    public enum Kind { NUMBER, EMAIL, YES_NO }
}
