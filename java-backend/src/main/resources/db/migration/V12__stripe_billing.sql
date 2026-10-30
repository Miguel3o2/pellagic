-- Stripe identifiers for the existing subscription row.
--
-- The plan and status remain the product's entitlement; these columns only let
-- the billing webhook find the account and let the customer portal find the
-- Stripe customer. A null customer means the account has never checked out, so
-- the portal endpoint can explain that instead of creating an empty customer.
ALTER TABLE subscriptions ADD COLUMN stripe_customer_id VARCHAR(255);
ALTER TABLE subscriptions ADD COLUMN stripe_subscription_id VARCHAR(255);

CREATE UNIQUE INDEX uk_subscriptions_stripe_customer
    ON subscriptions (stripe_customer_id);

CREATE UNIQUE INDEX uk_subscriptions_stripe_subscription
    ON subscriptions (stripe_subscription_id);
