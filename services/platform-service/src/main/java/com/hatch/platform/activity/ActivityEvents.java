package com.hatch.platform.activity;

import com.hatch.events.AccountConnected;
import com.hatch.events.FlowRunCompleted;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.platform.progress.Badge;
import com.hatch.platform.progress.ProgressService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// What other services' events add to the feed, and the badges they earn. Each event is handled once: its ID is kept in the same transaction as
// what it changed, so a second delivery finds it and does nothing. Runs inside the event's WorkspaceScope.
@Service
class ActivityEvents {

    // Milestones for a total of messages, or of a bot's finished chats. Past the last of these, every thousandth is one.
    private static final Set<Long> MILESTONES = Set.of(10L, 50L, 100L, 500L);
    private static final long MILESTONE_STEP = 1000;
    private static final long HUNDRED_MESSAGES = 100;

    // What a person's first message of each type from the inbox earns
    private static final Map<String, Badge> INBOX_BADGES = Map.of("text", Badge.FIRST_INBOX_REPLY, "template", Badge.FIRST_TEMPLATE_SENT);

    private final ActivityService activity;
    private final ActivityCountRepository counts;
    private final FlowRunCountRepository runCounts;
    private final ProcessedEventRepository processed;
    private final ProgressService progress;

    ActivityEvents(ActivityService activity, ActivityCountRepository counts, FlowRunCountRepository runCounts, ProcessedEventRepository processed, ProgressService progress) {
        this.activity = activity;
        this.counts = counts;
        this.runCounts = runCounts;
        this.processed = processed;
        this.progress = progress;
    }

    // Every connection gets its own item, so connecting a number again shows too
    @Transactional
    public void numberConnected(AccountConnected event) {
        if (!firstTime(event.eventId())) return;
        activity.numberConnected(event.eventId(), event.displayNumber(), event.verifiedName(), event.occurredAt());
        progress.award(Badge.NUMBER_CONNECTED, event.occurredAt());
    }

    // Counted, never listed: only the first message and the milestones become items
    @Transactional
    public void messageReceived(MessageReceived event) {
        if (!firstTime(event.eventId())) return;
        countOf(event.occurredAt()).messageReceived();
        long total = counts.totalMessagesReceived();
        if (total == 1) firstMessage(event);
        if (isMilestone(total)) activity.messagesMilestone(total, event.occurredAt());
        if (total == HUNDRED_MESSAGES) progress.award(Badge.HUNDRED_MESSAGES, event.occurredAt());
    }

    // A finished chat counts for the day and for its bot; the bot's milestones use the same steps as messages
    @Transactional
    public void runCompleted(FlowRunCompleted event) {
        if (!firstTime(event.eventId())) return;
        countOf(event.occurredAt()).runCompleted();
        FlowRunCount runCount = runCounts.findByFlowId(event.flowId()).orElseGet(() -> runCounts.save(new FlowRunCount(event.flowId())));
        int runsCompleted = runCount.runCompleted();
        if (runsCompleted == 1) progress.award(Badge.FIRST_BOT_CHAT, event.occurredAt());
        if (!isMilestone(runsCompleted)) return;
        activity.runsMilestone(event.flowId(), runsCompleted, event.occurredAt());
    }

    // Only what a person sends from the inbox; the bots' messages earn nothing. No processed-events row: a badge is
    // earned once anyway, so a second delivery finds it earned and does nothing.
    @Transactional
    public void messageSent(MessageSend event) {
        if (event.sender() != MessageSend.Sender.AGENT) return;
        Badge badge = INBOX_BADGES.get(event.type());
        if (badge == null) return;
        progress.award(badge, event.occurredAt());
    }

    static boolean isMilestone(long total) {
        if (MILESTONES.contains(total)) return true;
        return total >= MILESTONE_STEP && total % MILESTONE_STEP == 0;
    }

    private void firstMessage(MessageReceived event) {
        activity.firstMessage(event.contactName(), event.occurredAt());
        progress.award(Badge.FIRST_MESSAGE, event.occurredAt());
    }

    private ActivityCount countOf(Instant at) {
        LocalDate day = LocalDate.ofInstant(at, ZoneOffset.UTC);
        return counts.findByDay(day).orElseGet(() -> counts.save(new ActivityCount(day)));
    }

    private boolean firstTime(UUID eventId) {
        if (processed.existsById(eventId)) return false;
        processed.save(new ProcessedEvent(eventId, Instant.now()));
        return true;
    }
}
