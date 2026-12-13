-- message.received and flow.run.completed are handled on separate threads and both change a day's row. Without a
-- version, one save could overwrite the other's count; with it, the later one fails and its listener tries again.
ALTER TABLE activity_counts ADD COLUMN version INTEGER NOT NULL DEFAULT 0;
