-- Finishes V5. Postgres 18 stores each NOT NULL as a named constraint too, and those kept the table's old name.
ALTER TABLE reply_windows RENAME CONSTRAINT customer_windows_id_not_null TO reply_windows_id_not_null;
ALTER TABLE reply_windows RENAME CONSTRAINT customer_windows_workspace_id_not_null TO reply_windows_workspace_id_not_null;
ALTER TABLE reply_windows RENAME CONSTRAINT customer_windows_phone_number_id_not_null TO reply_windows_phone_number_id_not_null;
ALTER TABLE reply_windows RENAME CONSTRAINT customer_windows_wa_id_not_null TO reply_windows_wa_id_not_null;
ALTER TABLE reply_windows RENAME CONSTRAINT customer_windows_last_incoming_at_not_null TO reply_windows_last_incoming_at_not_null;
