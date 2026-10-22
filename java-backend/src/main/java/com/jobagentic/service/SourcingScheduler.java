package com.jobagentic.service;

import com.jobagentic.exception.ConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Refreshes the public feed on a timer.
 *
 * <p>Like the automation sweep, its job is to keep going: one provider being
 * down must not stop the next refresh. A cooldown refusal is not an error, so
 * it is logged at debug rather than as a failure.
 *
 * <p>Single instance. Two replicas would both fetch every board and race the
 * same unique keys; the database would keep the rows correct, but the third
 * party APIs would be read twice for no benefit.
 */
@Component
@ConditionalOnProperty(name = "app.sourcing.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class SourcingScheduler {

    private static final Logger logger = LoggerFactory.getLogger(SourcingScheduler.class);

    private final SourcingService sourcingService;

    public SourcingScheduler(SourcingService sourcingService) {
        this.sourcingService = sourcingService;
    }

    @Scheduled(
        fixedDelayString = "${app.sourcing.refresh-ms:21600000}",
        initialDelayString = "${app.sourcing.initial-delay-ms:60000}")
    public void refresh() {
        try {
            sourcingService.refresh();
        } catch (ConflictException e) {
            logger.debug("Sourcing refresh skipped: {}", e.getMessage());
        } catch (Exception e) {
            logger.error("Sourcing refresh failed; the next run will try again.", e);
        }
    }
}
