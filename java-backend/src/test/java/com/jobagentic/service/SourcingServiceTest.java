package com.jobagentic.service;

import com.jobagentic.model.SourcedJob;
import com.jobagentic.repository.SourcedJobRepository;
import com.jobagentic.service.sourcing.Board;
import com.jobagentic.service.sourcing.RawJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The feed's two hard rules: the same provider id is one row, and a posting
 * that leaves a board stops being active without being erased.
 */
@SpringBootTest
@ActiveProfiles("test")
class SourcingServiceTest {

    @Autowired
    private SourcingService sourcingService;

    @Autowired
    private SourcedJobRepository sourcedJobRepository;

    @Test
    void aSecondReadUpdatesTheSameRowAndDeactivatesWhatLeftTheBoard() {
        String token = "test-" + UUID.randomUUID();
        Board board = new Board("greenhouse", token, "Acme");

        RawJob first = new RawJob("1", "Acme", "ML Engineer",
            "Remote", "https://example.com/jobs/1", "Python and ranking.",
            "Engineering", "Full-time", true, LocalDateTime.of(2026, 10, 1, 12, 0));
        RawJob second = new RawJob("2", "Acme", "Data Engineer",
            "NYC", "https://example.com/jobs/2", "SQL and Spark.",
            "Data", "Full-time", null, LocalDateTime.of(2026, 10, 2, 12, 0));

        SourcingService.IngestOutcome inserted =
            sourcingService.applyBoard(board, List.of(first, second));
        assertEquals(2, inserted.created());
        assertEquals(0, inserted.updated());
        assertEquals(0, inserted.deactivated());
        assertEquals(2, sourcedJobRepository.findByProviderAndBoard("greenhouse", token).size());

        RawJob renamed = new RawJob("1", "Acme", "Staff ML Engineer",
            "Remote", "https://example.com/jobs/1", "Python, ranking and retrieval.",
            "Engineering", "Full-time", true, LocalDateTime.of(2026, 10, 1, 12, 0));

        SourcingService.IngestOutcome updated =
            sourcingService.applyBoard(board, List.of(renamed));
        assertEquals(0, updated.created());
        assertEquals(1, updated.updated());
        assertEquals(1, updated.deactivated());

        SourcedJob kept = sourcedJobRepository
            .findByProviderAndExternalId("greenhouse", "1").orElseThrow();
        assertEquals("Staff ML Engineer", kept.getTitle());
        assertTrue(kept.isActive());

        SourcedJob gone = sourcedJobRepository
            .findByProviderAndExternalId("greenhouse", "2").orElseThrow();
        assertFalse(gone.isActive(), "a posting no longer on the board must leave the feed");
        assertEquals("Data Engineer", gone.getTitle(), "the row is kept as history, not deleted");

        // It came back. The old row is reactivated rather than inserted twice.
        SourcingService.IngestOutcome returned =
            sourcingService.applyBoard(board, List.of(second));
        assertEquals(0, returned.created());
        assertEquals(1, returned.updated());
        assertTrue(sourcedJobRepository.findByProviderAndExternalId("greenhouse", "2")
            .orElseThrow().isActive());
        assertEquals(2, sourcedJobRepository.findByProviderAndBoard("greenhouse", token).size());
    }

    @Test
    void duplicateIdsInOneResponseAreAppliedOnce() {
        String token = "test-" + UUID.randomUUID();
        Board board = new Board("lever", token, "Acme");
        RawJob job = new RawJob("same", "Acme", "ML Engineer",
            "Remote", "https://example.com/jobs/same", "Ranking and Python.",
            "Engineering", "Full-time", true, null);

        SourcingService.IngestOutcome outcome =
            sourcingService.applyBoard(board, List.of(job, job));

        assertEquals(1, outcome.created());
        assertEquals(0, outcome.updated());
        assertEquals(1, sourcedJobRepository.findByProviderAndBoard("lever", token).size());
    }
}
