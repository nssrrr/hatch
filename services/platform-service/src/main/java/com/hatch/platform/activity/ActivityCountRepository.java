package com.hatch.platform.activity;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

// Scoped to the current workspace by @TenantId on ActivityCount
interface ActivityCountRepository extends JpaRepository<ActivityCount, UUID> {

    Optional<ActivityCount> findByDay(LocalDate day);

    @Query("select coalesce(sum(c.messagesReceived), 0) from ActivityCount c")
    long totalMessagesReceived();

    @Query("select new com.hatch.platform.activity.ActivityWeek(coalesce(sum(c.messagesReceived), 0), coalesce(sum(c.runsCompleted), 0)) from ActivityCount c where c.day >= :since")
    ActivityWeek sumSince(LocalDate since);
}
