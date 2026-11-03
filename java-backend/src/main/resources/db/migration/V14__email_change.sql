-- A confirmed address change needs a place to hold the proposed address and
-- the hashed code sent to it. The existing email stays authoritative until the
-- code is confirmed, so a mistyped address cannot lock the account out.
ALTER TABLE users ADD COLUMN pending_email VARCHAR(255);
ALTER TABLE users ADD COLUMN email_change_code VARCHAR(255);
ALTER TABLE users ADD COLUMN email_change_expiry TIMESTAMP;
