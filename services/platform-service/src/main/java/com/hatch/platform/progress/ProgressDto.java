package com.hatch.platform.progress;

import java.time.Instant;
import java.util.List;

// Every badge, earned or still to earn (earnedAt is null), and the getting-started checklist, step by step
public record ProgressDto(List<BadgeDto> badges, List<ChecklistStep> checklist) {

    public record BadgeDto(String badge, Instant earnedAt) {
    }

    // step is the badge that ticks it
    public record ChecklistStep(String step, boolean done) {
    }
}
