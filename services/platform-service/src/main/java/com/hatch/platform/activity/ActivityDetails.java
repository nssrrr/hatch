package com.hatch.platform.activity;

import com.fasterxml.jackson.annotation.JsonInclude;

// What an item says beyond its kind, actor and bot. Each kind fills in only what it needs; the rest stays out of the JSON.
// number and businessName: a connected WhatsApp number as Meta shows it; contactName: the customer who wrote; count: a
// milestone's number of messages, or of chats a bot finished; badge: the badge earned (Badge in progress/).
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ActivityDetails(Integer version, String number, String businessName, String contactName, Integer count, String badge) {

    static ActivityDetails none() {
        return new ActivityDetails(null, null, null, null, null, null);
    }

    static ActivityDetails ofVersion(int version) {
        return new ActivityDetails(version, null, null, null, null, null);
    }

    static ActivityDetails ofNumber(String number, String businessName) {
        return new ActivityDetails(null, number, businessName, null, null, null);
    }

    static ActivityDetails ofContact(String contactName) {
        return new ActivityDetails(null, null, null, contactName, null, null);
    }

    static ActivityDetails ofCount(int count) {
        return new ActivityDetails(null, null, null, null, count, null);
    }

    static ActivityDetails ofBadge(String badge) {
        return new ActivityDetails(null, null, null, null, null, badge);
    }
}
