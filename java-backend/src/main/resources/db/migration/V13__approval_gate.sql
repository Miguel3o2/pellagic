-- A review gate between preparation and sending.
--
-- The automation flag is consent for the agent to prepare work. It is not the
-- same as consent to send every packet without looking. When this column is
-- true, a sweep leaves the frozen packet in PENDING_APPROVAL and a person must
-- release it from the dashboard before the browser can claim it.
--
-- Existing accounts default to false, which preserves the standing instruction
-- they already gave.
ALTER TABLE subscriptions ADD COLUMN require_approval BOOLEAN NOT NULL DEFAULT FALSE;
