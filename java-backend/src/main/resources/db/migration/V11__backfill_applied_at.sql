-- Give older APPLIED rows the date the pipeline has been assuming they had.
--
-- applied_at arrived in V5, after tracked_jobs already had rows. New transitions
-- into APPLIED stamp it in the same transaction, but rows that were already in
-- APPLIED when V5 ran keep a null. Every follow-up window and every "applied N
-- days ago" read hangs off this column, so a null is not a harmless gap: it makes
-- an old application invisible to the planner.
--
-- The event log is the best evidence of when the application was actually sent.
-- Take the latest transition into APPLIED; if the row predates the event log,
-- fall back to the last time the row changed, then to its creation, and only
-- then to now. The fallback is an estimate, but it is a dated estimate rather
-- than a silent null, and the alternative - inventing a date for every row from
-- the migration clock - would be worse.
--
-- Portable between H2 and PostgreSQL: a correlated scalar subquery, no
-- database-specific date functions.
UPDATE tracked_jobs
SET applied_at = COALESCE(
    (SELECT MAX(e.created_at)
       FROM tracked_job_events e
      WHERE e.tracked_job_id = tracked_jobs.id
        AND e.to_status = 'APPLIED'),
    updated_at,
    created_at,
    CURRENT_TIMESTAMP
)
WHERE status = 'APPLIED'
  AND applied_at IS NULL;
