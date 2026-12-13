package com.hatch.platform.progress;

import com.hatch.platform.activity.ActivityService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// The workspace's badges and checklist. A badge is awarded in the transaction of what earned it, so it never shows for
// something that rolled back. Every call runs in the current workspace.
@Service
public class ProgressService {

    // The getting-started checklist is these badges, so the two can never disagree
    private static final List<Badge> CHECKLIST = List.of(Badge.NUMBER_CONNECTED, Badge.FIRST_BOT_LIVE, Badge.FIRST_MESSAGE, Badge.FIRST_INBOX_REPLY, Badge.FIRST_TEMPLATE_SENT);

    private final EarnedBadgeRepository earnedBadges;
    private final ActivityService activity;

    ProgressService(EarnedBadgeRepository earnedBadges, ActivityService activity) {
        this.earnedBadges = earnedBadges;
        this.activity = activity;
    }

    // Earning a badge twice does nothing. Two threads earning it at once: UNIQUE (workspace_id, badge) fails the later
    // one, and its event is tried again, which then finds the badge earned.
    @Transactional(propagation = Propagation.MANDATORY)
    public void award(Badge badge, Instant at) {
        if (earnedBadges.existsByBadge(badge)) return;
        earnedBadges.save(new EarnedBadge(badge, at));
        activity.badgeEarned(badge.name(), at);
    }

    @Transactional(readOnly = true)
    public ProgressDto read() {
        Map<Badge, Instant> earned = earnedAt();
        List<ProgressDto.BadgeDto> badges = new ArrayList<>();
        for (Badge badge : Badge.values()) badges.add(new ProgressDto.BadgeDto(badge.name(), earned.get(badge)));
        List<ProgressDto.ChecklistStep> checklist = new ArrayList<>();
        for (Badge step : CHECKLIST) checklist.add(new ProgressDto.ChecklistStep(step.name(), earned.containsKey(step)));
        return new ProgressDto(badges, checklist);
    }

    private Map<Badge, Instant> earnedAt() {
        Map<Badge, Instant> earned = new EnumMap<>(Badge.class);
        for (EarnedBadge badge : earnedBadges.findAll()) earned.put(badge.badge(), badge.earnedAt());
        return earned;
    }
}
