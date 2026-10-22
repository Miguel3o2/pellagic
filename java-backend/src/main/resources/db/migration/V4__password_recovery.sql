-- Password recovery, and the end of the sessions a password change should not
-- survive.
--
-- The reset code gets its own columns rather than sharing the signup
-- verification code. They are different grants: one confirms that a new address
-- belongs to you, the other takes over an account that already exists. A code
-- issued for one must not be spendable on the other, and sharing a column would
-- make that a question about timing rather than a property of the schema.
--
-- token_version is what makes "I changed my password" mean something. Every
-- token carries the version that was current when it was signed, and the auth
-- filter ignores a token whose version is stale. Bumping the column therefore
-- retires every session that was open before the change — which is the whole
-- point of changing a password you think someone else has.
--
-- Tokens signed before this migration carry no version at all and read as 0,
-- which is what these rows start at, so upgrading signs nobody out.
ALTER TABLE users ADD COLUMN password_reset_code VARCHAR(255);

ALTER TABLE users ADD COLUMN password_reset_expiry TIMESTAMP;

ALTER TABLE users ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0;
