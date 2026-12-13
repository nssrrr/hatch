-- An approved template an agent sent (008): which one, in which language. text holds its filled-in body.
ALTER TABLE messages ADD COLUMN template_name VARCHAR(512);
ALTER TABLE messages ADD COLUMN template_language VARCHAR(16);
