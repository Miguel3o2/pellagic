package com.jobagentic.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * What a subscription buys, in applications sent per calendar month.
 *
 * <p>These are the product's numbers, not an implementation detail: the
 * allowance is what the automation engine budgets against, and the plan name is
 * stored so changing a price later does not silently change an existing
 * customer's quota. A plan change is a row change, made by billing, not by the
 * engine.
 */
public enum SubscriptionPlan {
    FREE(0),
    STARTER(200),
    PRO(1000);

    private final int monthlyAllowance;

    SubscriptionPlan(int monthlyAllowance) {
        this.monthlyAllowance = monthlyAllowance;
    }

    public int monthlyAllowance() {
        return monthlyAllowance;
    }

    public static Optional<SubscriptionPlan> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String wanted = value.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
            .filter(plan -> plan.name().equals(wanted))
            .findFirst();
    }

    public static String names() {
        return String.join(", ", Arrays.stream(values()).map(Enum::name).toList());
    }
}
