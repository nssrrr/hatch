package com.hatch.platform.activity;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

// Scoped to the current workspace by @TenantId on ActivityItem and Flow. Users aren't workspace data, so the join on
// them adds only a name. A badge shares its moment with what earned it, and shows above it.
interface ActivityRepository extends JpaRepository<ActivityItem, UUID> {

    @Query("select new com.hatch.platform.activity.ActivityRow(a.id, a.kind, a.occurredAt, u.name, a.flowId, f.name, a.details) from ActivityItem a left join User u on u.keycloakId = a.actorKeycloakId left join Flow f on f.id = a.flowId order by a.occurredAt desc, case when a.kind = com.hatch.platform.activity.ActivityItem.Kind.BADGE_EARNED then 0 else 1 end limit 50")
    List<ActivityRow> findNewest();

    // Flows is platform's own table; the tenant filter applies to it as to every entity in the query
    @Query("select count(f) from Flow f where f.liveVersion is not null")
    long countLiveFlows();
}
