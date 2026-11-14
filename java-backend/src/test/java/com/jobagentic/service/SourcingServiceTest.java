package com.jobagentic.service;

import com.jobagentic.dto.SourcedJobPageResponse;
import com.jobagentic.model.SourcedJob;
import com.jobagentic.repository.SourcedJobRepository;
import com.jobagentic.service.sourcing.Board;
import com.jobagentic.service.sourcing.RawJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void overlappingSavedSearchesUpdateOneRowInsteadOfFailingTheBoard() {
        String firstToken = "test-" + UUID.randomUUID();
        String secondToken = "test-" + UUID.randomUUID();
        Board softwareSearch = new Board("jooble", firstToken, "Jooble");
        Board dataSearch = new Board("jooble", secondToken, "Jooble");
        String externalId = "shared-" + UUID.randomUUID();
        RawJob shared = new RawJob(externalId, "Acme", "ML Engineer",
            "United Kingdom", "https://example.com/jobs/" + externalId, "Ranking and Python.",
            "Engineering", "Full-time", null, null);

        SourcingService.IngestOutcome first =
            sourcingService.applyBoard(softwareSearch, List.of(shared));
        assertEquals(1, first.created());

        // The same posting comes back from a second saved search for the same
        // provider. It must update the row, not insert a duplicate the unique
        // index would reject - that failure used to fail the whole board.
        SourcingService.IngestOutcome second =
            sourcingService.applyBoard(dataSearch, List.of(shared));
        assertEquals(0, second.created(), "the second search must not insert a duplicate");
        assertEquals(1, second.updated());
        SourcedJob stored = sourcedJobRepository
            .findByProviderAndExternalId("jooble", externalId).orElseThrow();
        assertEquals(firstToken, stored.getBoard(), "ownership stays with the search that first stored it");
    }

    @Test
    void oneSearchDoesNotDeactivateAPostingAnotherSearchStillReturns() {
        String firstToken = "test-" + UUID.randomUUID();
        String secondToken = "test-" + UUID.randomUUID();
        Board firstSearch = new Board("jooble", firstToken, "Jooble");
        Board secondSearch = new Board("jooble", secondToken, "Jooble");
        String externalId = "shared-" + UUID.randomUUID();
        RawJob job = new RawJob(externalId, "Acme", "ML Engineer",
            "United Kingdom", "https://example.com/jobs/" + externalId, "Ranking and Python.",
            "Engineering", "Full-time", null, null);

        Set<String> seenThisRefresh = new HashSet<>();
        sourcingService.applyBoard(firstSearch, List.of(job), seenThisRefresh);
        sourcingService.applyBoard(secondSearch, List.of(job), seenThisRefresh);

        // The owning search no longer returns it, but another search does.
        SourcingService.IngestOutcome outcome =
            sourcingService.applyBoard(firstSearch, List.of(), seenThisRefresh);

        assertEquals(0, outcome.deactivated(), "another saved search still returns it");
        assertTrue(sourcedJobRepository.findByProviderAndExternalId("jooble", externalId)
            .orElseThrow().isActive());
    }

    @Test
    void salaryIsAnnualisedFromTheStatedPeriodAndFilteredOnlyWithinItsCurrency() {
        String token = "test-" + UUID.randomUUID();
        Board board = new Board("lever", token, "Acme");
        String externalId = "salary-" + UUID.randomUUID();
        String title = "Salary Probe " + token;
        RawJob job = new RawJob(externalId, "Acme", title,
            "London", "https://example.com/jobs/" + externalId, "Ranking and Python.",
            "Engineering", "Full-time", false, null,
            "£4,000 per month",
            new BigDecimal("4000.00"), new BigDecimal("4000.00"), "GBP", "MONTH");

        sourcingService.applyBoard(board, List.of(job));

        SourcedJob stored = sourcedJobRepository
            .findByProviderAndExternalId("lever", externalId).orElseThrow();
        assertEquals("GBP", stored.getSalaryCurrency());
        assertEquals("MONTH", stored.getSalaryPeriod());
        assertEquals(new BigDecimal("48000.00"), stored.getSalaryAnnualMin(),
            "a monthly range is multiplied by 12, not converted");
        assertEquals(new BigDecimal("48000.00"), stored.getSalaryAnnualMax());

        SourcedJobPageResponse inPounds = sourcingService.list(
            999_999L, token, null, null, null, null,
            new BigDecimal("47000"), "GBP", false, 0, 20);
        assertEquals(1, inPounds.getTotal());
        assertEquals(stored.getId(), inPounds.getItems().get(0).getId());
        assertEquals(new BigDecimal("48000.00"),
            inPounds.getItems().get(0).getSalaryAnnualMin());

        SourcedJobPageResponse inEuros = sourcingService.list(
            999_999L, token, null, null, null, null,
            new BigDecimal("47000"), "EUR", false, 0, 20);
        assertEquals(0, inEuros.getTotal(),
            "a GBP range must not satisfy a EUR filter");
    }

    @Test
    void aSalaryFloorWithoutACurrencyIsRejectedRatherThanComparedAcrossCurrencies() {
        assertThrows(IllegalArgumentException.class,
            () -> sourcingService.list(999_999L, null, null, null, null, null,
                new BigDecimal("50000"), "", false, 0, 20));
    }
}
