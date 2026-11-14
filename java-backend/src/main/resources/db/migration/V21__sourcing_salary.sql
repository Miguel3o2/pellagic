-- Salary on the shared feed.
--
-- The columns separate three different facts:
--   salary_text    the provider's own wording, shown as written
--   salary_min/max the amount in the currency and period the provider stated
--   salary_annual_* the same amount converted to a year, for comparison only
--
-- The annual columns are null when the period is unknown. They are arithmetic,
-- not an estimate: hourly is multiplied by 2,080, daily by 260, weekly by 52 and
-- monthly by 12. There is deliberately no currency conversion column. A filter
-- names a currency, and only rows in that currency are compared.
--
-- A posting with no pay keeps nulls rather than a zero, so "not disclosed" stays
-- distinguishable from "unpaid".
ALTER TABLE sourced_jobs ADD COLUMN salary_text VARCHAR(255);
ALTER TABLE sourced_jobs ADD COLUMN salary_min NUMERIC(12, 2);
ALTER TABLE sourced_jobs ADD COLUMN salary_max NUMERIC(12, 2);
ALTER TABLE sourced_jobs ADD COLUMN salary_currency VARCHAR(3);
ALTER TABLE sourced_jobs ADD COLUMN salary_period VARCHAR(16);
ALTER TABLE sourced_jobs ADD COLUMN salary_annual_min NUMERIC(14, 2);
ALTER TABLE sourced_jobs ADD COLUMN salary_annual_max NUMERIC(14, 2);

-- The filter is "a role whose posted range reaches this annual figure, in this
-- currency". The index covers the currency first because a filter without a
-- currency is rejected rather than compared across currencies.
CREATE INDEX idx_sourced_jobs_salary ON sourced_jobs (salary_currency, salary_annual_max);
