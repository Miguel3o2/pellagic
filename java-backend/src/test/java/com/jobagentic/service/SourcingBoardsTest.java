package com.jobagentic.service;

import com.jobagentic.service.sourcing.Board;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The configuration grammar for public feeds and keyed saved searches.
 *
 * <p>A public feed uses the same {@code provider:token} shape as an ATS board.
 * A keyed search keeps its query in the token, which means the token grammar
 * has to allow colons there without loosening the ATS tokens that are already
 * deployed.
 */
class SourcingBoardsTest {

    @Test
    void publicFeedsGetReadableFallbackCompanyLabels() {
        List<Board> boards = SourcingService.parseBoards(
            "remoteok:all,remotive:all,arbeitnow:all");

        assertEquals(3, boards.size());
        assertEquals("Remote OK", boards.get(0).company());
        assertEquals("Remotive", boards.get(1).company());
        assertEquals("Arbeitnow", boards.get(2).company());
    }

    @Test
    void keyedSearchesKeepTheQueryAndPlaceInTheToken() {
        Board adzuna = SourcingService.parseBoards(
            "adzuna:gb:software-engineer:london").get(0);
        assertEquals("adzuna", adzuna.provider());
        assertEquals("gb:software-engineer:london", adzuna.token());

        Board jooble = SourcingService.parseBoards(
            "jooble:software-engineer:london").get(0);
        assertEquals("jooble", jooble.provider());
        assertEquals("software-engineer:london", jooble.token());

        Board careerjet = SourcingService.parseBoards(
            "careerjet:en_GB:software-engineer:london").get(0);
        assertEquals("careerjet", careerjet.provider());
        assertEquals("en_GB:software-engineer:london", careerjet.token());
    }

    @Test
    void duplicateEntriesAreReadOnce() {
        List<Board> boards = SourcingService.parseBoards(
            "remoteok:all,remoteok:all,remotive:all");

        assertEquals(2, boards.size());
    }

    @Test
    void anUnknownProviderIsRejected() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
            () -> SourcingService.parseBoards("linkedin:acme"));
        assertTrue(failure.getMessage().contains("unknown provider"));
    }

    @Test
    void anAtsTokenStillCannotContainASecondColon() {
        assertThrows(IllegalStateException.class,
            () -> SourcingService.parseBoards("greenhouse:acme:extra"));
    }

    @Test
    void spacesAreRejectedInEveryToken() {
        assertThrows(IllegalStateException.class,
            () -> SourcingService.parseBoards("adzuna:gb:software engineer"));
        assertThrows(IllegalStateException.class,
            () -> SourcingService.parseBoards("remoteok:all jobs"));
    }
}
