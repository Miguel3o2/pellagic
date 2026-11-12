-- A cancellation the customer can see, not only a Stripe dashboard fact.
--
-- cancel_at_period_end says the next renewal will not happen. billing_period_end
-- is the last moment the paid allowance remains usable. Both are written from
-- the signed Stripe webhook, so the page can state the same fact Stripe will
-- bill from rather than guessing from the calendar-month quota period.
ALTER TABLE subscriptions ADD COLUMN cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE subscriptions ADD COLUMN billing_period_end TIMESTAMP;
