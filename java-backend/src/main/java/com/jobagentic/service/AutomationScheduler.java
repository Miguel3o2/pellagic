package com.jobagentic.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the sweep on a timer.
 *
 * <p>Its whole job is to not die: a sweep that throws must not stop the next
 * one, or a single bad row would silently end automation for everyone until a
 * restart. The service's own transaction still decides what counts as one pass.
 *
 * <p>Single instance, like the rest of the deployment. A fleet needs a shared
 * claim (the task lease is already the shape of it) before every replica can run
 * this safely.
 */
@Component
@ConditionalOnProperty(name = "app.automation.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class AutomationScheduler {

    private static final Logger logger = LoggerFactory.getLogger(AutomationScheduler.class);

    private final AutomationService automationService;

    public AutomationScheduler(AutomationService automationService) {
        this.automationService = automationService;
    }

    @Scheduled(
        fixedDelayString = "${app.automation.tick-ms:60000}",
        initialDelayString = "${app.automation.initial-delay-ms:15000}")
    public void tick() {
        try {
            automationService.sweep();
        } catch (Exception e) {
            logger.error("Automation sweep failed; the next tick will try again.", e);
        }
    }
}
