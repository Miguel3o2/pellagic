package com.jobagentic.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the saved-search digest once a day.
 *
 * <p>Off unless {@code SAVED_SEARCH_DIGEST_ENABLED=true}. Email is a side effect
 * a local checkout must not have by default: the development build can be
 * pointed at a real SMTP account, and a scheduler that starts emailing saved
 * searches the moment someone runs the app is the wrong surprise. Production
 * enables it deliberately.
 *
 * <p>The cron is in UTC because the audience is not in one timezone. A single
 * daily send at a fixed hour is a compromise, not a promise of local morning
 * delivery; the copy does not claim otherwise.
 */
@Component
@ConditionalOnProperty(name = "app.saved-searches.digest-enabled", havingValue = "true")
public class SavedSearchDigestScheduler {

    private static final Logger logger = LoggerFactory.getLogger(SavedSearchDigestScheduler.class);

    private final SavedSearchDigestService digestService;

    public SavedSearchDigestScheduler(SavedSearchDigestService digestService) {
        this.digestService = digestService;
    }

    @Scheduled(
        cron = "${app.saved-searches.digest-cron:0 30 7 * * *}",
        zone = "UTC")
    public void run() {
        try {
            digestService.sendDue();
        } catch (Exception e) {
            logger.error("Saved-search digest run failed; the next run will try again.", e);
        }
    }
}
