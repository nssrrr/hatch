package com.hatch.connector.template;

// What a sync changed, so the page can say "2 new, 1 updated". All zeros when everything was already up to date.
record TemplateSyncResult(int added, int updated, int removed) {

    static final TemplateSyncResult NOTHING = new TemplateSyncResult(0, 0, 0);
    static final TemplateSyncResult ADDED_ONE = new TemplateSyncResult(1, 0, 0);
    static final TemplateSyncResult UPDATED_ONE = new TemplateSyncResult(0, 1, 0);

    static TemplateSyncResult removed(int count) {
        return new TemplateSyncResult(0, 0, count);
    }

    TemplateSyncResult plus(TemplateSyncResult other) {
        return new TemplateSyncResult(added + other.added, updated + other.updated, removed + other.removed);
    }
}
