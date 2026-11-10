-- Imported job lists and user-captured postings.
--
-- The tracker already stores one row per role. An imported row needs two
-- extra facts that a scored posting does not: whether the source labelled it
-- an easy apply, and the date the source said it was posted. Both are nullable
-- or defaulted so every existing row keeps its current meaning.
--
-- The source column is intentionally a free string. Imported rows use the
-- site name (LINKEDIN, INDEED, GLASSDOOR, JOBSTREET) or IMPORTED/CAPTURED,
-- while rows created by the evaluation workspace keep LIBRARY, PASTED,
-- EVALUATION or SOURCED. The service validates the value against that set.
ALTER TABLE tracked_jobs ADD COLUMN easy_apply BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE tracked_jobs ADD COLUMN posted_at DATE;
