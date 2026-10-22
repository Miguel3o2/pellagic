-- One account per real mailbox, rather than per typed address.
--
-- Gmail ignores dots in the local part and treats everything after a '+' as a
-- tag, so j.doe+news@gmail.com and jdoe@gmail.com are the same inbox. The
-- canonical form folds those together, and the unique index below is what
-- actually stops one person holding several accounts.
--
-- Existing rows are back-filled with their lower-cased address. That is already
-- the canonical form for every non-Gmail domain, and for Gmail addresses with no
-- dots or tags — the only kind that could exist before this migration.
ALTER TABLE users ADD COLUMN email_canonical VARCHAR(255);

UPDATE users SET email_canonical = LOWER(email);

CREATE UNIQUE INDEX uk_users_email_canonical ON users (email_canonical);
