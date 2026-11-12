-- Review is the launch stance, not an optional extra.
--
-- V13 added the gate with a FALSE default so existing standing instructions
-- were preserved. That was the wrong default for a product whose promise is
-- "the agent prepares, a person releases". New rows now start behind the gate,
-- and existing rows are moved behind it once. An operator can still allow
-- unattended submission deliberately with AUTOMATION_ALLOW_UNATTENDED=true.
ALTER TABLE subscriptions ALTER COLUMN require_approval SET DEFAULT TRUE;

UPDATE subscriptions SET require_approval = TRUE;
