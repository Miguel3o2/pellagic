package com.jobagentic.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubscriptionPlanTest {

    @Test
    void proAllowanceIsDeliverableAtTheDefaultDailyLimit() {
        // 22 sends a day over the shortest month (28 days) is 616, so the
        // 600-application headline is deliverable in every calendar month. The
        // old 1,000 headline could never be delivered without changing the
        // automation safety limit.
        assertEquals(600, SubscriptionPlan.PRO.monthlyAllowance());
        assertTrue(SubscriptionPlan.PRO.monthlyAllowance() <= 22 * 28);
    }
}
