-- Same words everywhere: the inbox and the UI call this the reply window, so the connector does too (005). Constraints
-- are renamed with the table so error messages and \d name it the same way; renaming a primary or unique key renames
-- its index too.
ALTER TABLE customer_windows RENAME TO reply_windows;
ALTER TABLE reply_windows RENAME CONSTRAINT customer_windows_pkey TO reply_windows_pkey;
ALTER TABLE reply_windows RENAME CONSTRAINT customer_windows_phone_number_id_wa_id_key TO reply_windows_phone_number_id_wa_id_key;
ALTER TABLE reply_windows RENAME CONSTRAINT customer_windows_workspace_id_check TO reply_windows_workspace_id_check;
