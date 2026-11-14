-- Correct the canonical URL rule from V23.
--
-- V23 removed the whole query string. That is wrong for boards whose posting id
-- lives in a query parameter: every Stripe Greenhouse URL is
-- https://stripe.com/jobs/search?gh_jid=..., so 481 distinct roles collapsed
-- into one feed row. The runtime rule now keeps every parameter except known
-- tracking ones (utm_*, ref, gh_src, ...), sorts what remains, lowercases the
-- host and drops the fragment and trailing slashes.
--
-- Rewriting this in portable SQL would mean parsing individual parameters. The
-- safe move is to reset the column to a value that cannot merge anything: the
-- raw URL without its fragment. Each row is rewritten with the real rule the
-- next time its board is read, and until then the feed simply does not dedupe
-- those rows. A missed duplicate is better than hiding a live role.
UPDATE sourced_jobs
SET canonical_url = NULLIF(regexp_replace(job_url, '#.*$', ''), '');
