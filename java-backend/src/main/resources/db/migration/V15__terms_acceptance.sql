-- Record the Terms of Service / Privacy Policy version accepted at sign-up.
--
-- Existing rows keep NULL: they were created before acceptance was recorded,
-- and inventing a version for them would be a false statement about what they
-- agreed to. New sign-ups carry the configured version and the server's
-- timestamp.
ALTER TABLE users ADD COLUMN terms_version VARCHAR(32);
ALTER TABLE users ADD COLUMN terms_accepted_at TIMESTAMP;
