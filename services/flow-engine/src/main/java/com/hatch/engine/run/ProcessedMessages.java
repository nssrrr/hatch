package com.hatch.engine.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// The engine's dedupe log of incoming messages, as in the connector. Insert-first on the primary key, not check-then-insert:
// when two copies of one message arrive together, the second insert waits for the first transaction and then inserts
// nothing. The insert is part of the run's transaction, so a run that fails and rolls back is tried again.
@Repository
class ProcessedMessages {

    private final JdbcTemplate jdbc;

    ProcessedMessages(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // True the first time a wamid is seen, false for every copy after that
    boolean markProcessed(String wamid) {
        int inserted = jdbc.update("INSERT INTO processed_messages (wamid, processed_at) VALUES (?, now()) ON CONFLICT (wamid) DO NOTHING", wamid);
        return inserted == 1;
    }
}
