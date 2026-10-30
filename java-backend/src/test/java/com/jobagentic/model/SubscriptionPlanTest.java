package com.jobagentic.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubscriptionPlanTest {

    @Test
    void proAllowanceIsDeliverableAtTheDefaultDailyLimit() {
        // 20 sends a day over a 30-day month is 600. The old 1,000 headline
        // could never be delivered without changing the automation safety limit.
        assertEquals(600, SubscriptionPlan.PRO.monthlyAllowance());
        assertTrue(SubscriptionPlan.PRO.monthlyAllowance() <= 20 * 31);
    }
}
