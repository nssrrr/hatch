package com.hatch.platform.activity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

// The workspace's activity feed: recording what happened, and reading the newest items back. Every call runs in the
// current workspace.
@Service
public class ActivityService {

    // The quick numbers cover today and the 6 days before it, so "this week" never starts empty on a Monday
    private static final int WEEK_DAYS_BEFORE_TODAY = 6;

    private final ActivityRepository items;
    private final ActivityCountRepository counts;
    private final JsonMapper jsonMapper;

    ActivityService(ActivityRepository items, ActivityCountRepository counts, JsonMapper jsonMapper) {
        this.items = items;
        this.counts = counts;
        this.jsonMapper = jsonMapper;
    }

    // In the publish's own transaction, so the feed never shows a publish that rolled back
    @Transactional(propagation = Propagation.MANDATORY)
    public void flowPublished(UUID flowId, int version, String publishedBy, Instant at) {
        record(ActivityItem.Kind.FLOW_PUBLISHED, at, publishedBy, flowId, ActivityDetails.ofVersion(version), "published:" + flowId + ":" + version);
    }

    // A version is turned off at most once: turning the bot on again always publishes a new one
    @Transactional(propagation = Propagation.MANDATORY)
    public void flowTurnedOff(UUID flowId, int version, String turnedOffBy, Instant at) {
        record(ActivityItem.Kind.FLOW_TURNED_OFF, at, turnedOffBy, flowId, ActivityDetails.ofVersion(version), "turned-off:" + flowId + ":" + version);
    }

    // One per connection event: connecting a number again is news too
    @Transactional(propagation = Propagation.MANDATORY)
    void numberConnected(UUID eventId, String number, String businessName, Instant at) {
        record(ActivityItem.Kind.NUMBER_CONNECTED, at, null, null, ActivityDetails.ofNumber(number, businessName), "number-connected:" + eventId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void firstMessage(String contactName, Instant at) {
        record(ActivityItem.Kind.FIRST_MESSAGE, at, null, null, ActivityDetails.ofContact(contactName), "first-message");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void messagesMilestone(long messages, Instant at) {
        record(ActivityItem.Kind.MESSAGES_MILESTONE, at, null, null, ActivityDetails.ofCount(Math.toIntExact(messages)), "messages:" + messages);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void runsMilestone(UUID flowId, int runsCompleted, Instant at) {
        record(ActivityItem.Kind.RUNS_MILESTONE, at, null, flowId, ActivityDetails.ofCount(runsCompleted), "runs:" + flowId + ":" + runsCompleted);
    }

    // Each badge is earned once, so its item is too
    @Transactional(propagation = Propagation.MANDATORY)
    public void badgeEarned(String badge, Instant at) {
        record(ActivityItem.Kind.BADGE_EARNED, at, null, null, ActivityDetails.ofBadge(badge), "badge:" + badge);
    }

    // The actor is who joined. One per invite: someone who leaves and is invited back gets a new invite, so a new item.
    @Transactional(propagation = Propagation.MANDATORY)
    public void memberJoined(UUID inviteId, String joinedBy, Instant at) {
        record(ActivityItem.Kind.MEMBER_JOINED, at, joinedBy, null, ActivityDetails.none(), "joined:" + inviteId);
    }

    @Transactional(readOnly = true)
    public ActivityNumbersDto numbers() {
        LocalDate since = LocalDate.now(ZoneOffset.UTC).minusDays(WEEK_DAYS_BEFORE_TODAY);
        ActivityWeek week = counts.sumSince(since);
        return new ActivityNumbersDto(items.countLiveFlows(), week.messagesReceived(), week.runsCompleted(), since);
    }

    @Transactional(readOnly = true)
    public List<ActivityItemDto> newest() {
        List<ActivityItemDto> feed = new ArrayList<>();
        for (ActivityRow row : items.findNewest()) {
            ActivityDetails details = jsonMapper.readValue(row.details(), ActivityDetails.class);
            feed.add(ActivityItemDto.from(row, details));
        }
        return feed;
    }

    private void record(ActivityItem.Kind kind, Instant at, String actorKeycloakId, UUID flowId, ActivityDetails details, String dedupeKey) {
        items.save(new ActivityItem(kind, at, actorKeycloakId, flowId, jsonMapper.writeValueAsString(details), dedupeKey));
    }
}
