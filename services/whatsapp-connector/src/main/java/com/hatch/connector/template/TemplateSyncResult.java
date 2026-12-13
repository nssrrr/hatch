package com.hatch.connector.template;

import java.util.ArrayList;
import java.util.List;

// What a sync changed, so the page can say "2 new, 1 updated", and the business accounts Meta refused. All zeros and no
// refusals when everything was already up to date.
record TemplateSyncResult(int added, int updated, int removed, List<RefusedBusinessAccount> refused) {

    static final TemplateSyncResult NOTHING = new TemplateSyncResult(0, 0, 0, List.of());
    static final TemplateSyncResult ADDED_ONE = new TemplateSyncResult(1, 0, 0, List.of());
    static final TemplateSyncResult UPDATED_ONE = new TemplateSyncResult(0, 1, 0, List.of());

    static TemplateSyncResult removed(int count) {
        return new TemplateSyncResult(0, 0, count, List.of());
    }

    static TemplateSyncResult refused(String wabaId, String reason) {
        return new TemplateSyncResult(0, 0, 0, List.of(new RefusedBusinessAccount(wabaId, reason)));
    }

    TemplateSyncResult plus(TemplateSyncResult other) {
        List<RefusedBusinessAccount> allRefused = new ArrayList<>(refused);
        allRefused.addAll(other.refused);
        return new TemplateSyncResult(added + other.added, updated + other.updated, removed + other.removed, List.copyOf(allRefused));
    }
}
