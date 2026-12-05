package com.hatch.connector.webhook;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// The dedupe log of incoming messages. Insert-first on the primary key, not check-then-insert: when two copies of one
// message arrive together, the second insert waits for the first transaction and then inserts nothing.
@Repository
class ProcessedMessages {

    private final JdbcTemplate jdbc;

    ProcessedMessages(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // True the first time a wamid is seen, false for every copy after that
    boolean markProcessed(String wamid) {
        int inserted = jdbc.update("INSERT INTO processed_messages (wamid, received_at) VALUES (?, now()) ON CONFLICT (wamid) DO NOTHING", wamid);
        return inserted == 1;
    }
}
