package com.jobagentic.service;

import com.jobagentic.model.SavedSearch;
import com.jobagentic.model.SourcedJob;
import com.jobagentic.model.User;
import com.jobagentic.repository.SavedSearchRepository;
import com.jobagentic.repository.SourcedJobRepository;
import com.jobagentic.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The digest's hard rules: it only carries postings newer than the last
 * delivered email, it is one email per account, and a search's clock moves
 * only when the message was actually sent.
 */
@SpringBootTest
@ActiveProfiles("test")
class SavedSearchDigestTest {

    @Autowired
    private SavedSearchDigestService digestService;

    @Autowired
    private SavedSearchRepository savedSearchRepository;

    @Autowired
    private SourcedJobRepository sourcedJobRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private OneTimeCodeService mail;

    @BeforeEach
    void clearTables() {
        savedSearchRepository.deleteAll();
        sourcedJobRepository.deleteAll();
        // The real channel would print to the console; the mock makes the
        // delivered/failed distinction observable.
        when(mail.deliverNoticeReported(anyString(), anyString(), anyString())).thenReturn(true);
    }

    @Test
    void collectOnlyReturnsPostingsNewerThanTheLastEmail() {
        User user = createUser("digest.window@example.com", true);
        SavedSearch search = saveSearch(user, "Recent", LocalDateTime.now().minusDays(1));
        search.setCreatedAt(LocalDateTime.now().minusDays(3));
        savedSearchRepository.save(search);

        insertJob("Old Ranking Engineer", LocalDateTime.now().minusDays(2));
        insertJob("New Ranking Engineer", LocalDateTime.now().minusHours(2));

        List<SavedSearchDigestService.DigestSection> sections =
            digestService.collect(user.getId(), List.of(search));

        assertEquals(1, sections.size());
        assertEquals(1, sections.get(0).items().size());
        assertEquals(1, sections.get(0).total());
        assertEquals("New Ranking Engineer", sections.get(0).items().get(0).getTitle());
    }

    @Test
    void collectCapsThePostingsPerSearchButReportsTheFullTotal() {
        User user = createUser("digest.cap@example.com", true);
        // A new search has no lastDigestAt, so its window starts at creation.
        SavedSearch search = saveSearch(user, "Many", null);
        search.setCreatedAt(LocalDateTime.now().minusDays(1));
        savedSearchRepository.save(search);

        for (int i = 1; i <= 7; i++) {
            insertJob("Ranking Engineer " + i, LocalDateTime.now().minusHours(1));
        }

        List<SavedSearchDigestService.DigestSection> sections =
            digestService.collect(user.getId(), List.of(search));

        assertEquals(1, sections.size());
        assertEquals(SavedSearchDigestService.JOBS_PER_SEARCH, sections.get(0).items().size());
        assertEquals(7, sections.get(0).total());
    }

    @Test
    void sendDueEmailsVerifiedAccountsOnceAndOnlyMovesTheClockAfterSending() {
        User verified = createUser("digest.verified@example.com", true);
        User unverified = createUser("digest.unverified@example.com", false);
        SavedSearch verifiedSearch = saveSearch(verified, "Verified", null);
        SavedSearch unverifiedSearch = saveSearch(unverified, "Unverified", null);
        verifiedSearch.setCreatedAt(LocalDateTime.now().minusDays(1));
        unverifiedSearch.setCreatedAt(LocalDateTime.now().minusDays(1));
        savedSearchRepository.saveAll(List.of(verifiedSearch, unverifiedSearch));

        insertJob("New Ranking Engineer", LocalDateTime.now().minusHours(2));

        SavedSearchDigestService.DigestRunResult first = digestService.sendDue();

        assertEquals(1, first.usersEmailed());
        assertEquals(1, first.searchesIncluded());
        assertEquals(1, first.jobsIncluded());
        assertEquals(1, first.usersSkipped());
        assertEquals(0, first.usersFailed());

        assertNotNull(savedSearchRepository.findById(verifiedSearch.getId()).orElseThrow()
            .getLastDigestAt(), "a delivered email moves the search's clock");
        assertNull(savedSearchRepository.findById(unverifiedSearch.getId()).orElseThrow()
            .getLastDigestAt(), "an unverified address was never a delivery channel");

        // Nothing has been posted since, so the second run has nothing to send.
        SavedSearchDigestService.DigestRunResult second = digestService.sendDue();
        assertEquals(0, second.usersEmailed());
        assertEquals(0, second.jobsIncluded());
    }

    @Test
    void aFailedSendLeavesTheClockAloneSoTheWindowIsRetried() {
        User user = createUser("digest.failed@example.com", true);
        SavedSearch search = saveSearch(user, "Retry", null);
        search.setCreatedAt(LocalDateTime.now().minusDays(1));
        savedSearchRepository.save(search);
        insertJob("New Ranking Engineer", LocalDateTime.now().minusHours(2));

        when(mail.deliverNoticeReported(anyString(), anyString(), anyString())).thenReturn(false);

        SavedSearchDigestService.DigestRunResult run = digestService.sendDue();

        assertEquals(0, run.usersEmailed());
        assertEquals(1, run.usersFailed());
        assertNull(savedSearchRepository.findById(search.getId()).orElseThrow().getLastDigestAt(),
            "a failed send must not consume the window");
    }

    @Test
    void theEmailCarriesThePostingAndItsOwnUnsubscribeLink() {
        User user = createUser("digest.body@example.com", true);
        SavedSearch search = saveSearch(user, "Body", null);
        search.setCreatedAt(LocalDateTime.now().minusDays(1));
        savedSearchRepository.save(search);
        insertJob("New Ranking Engineer", LocalDateTime.now().minusHours(2));

        digestService.sendDue();

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(mail).deliverNoticeReported(eq("digest.body@example.com"), anyString(), body.capture());
        assertTrue(body.getValue().contains("New Ranking Engineer at Acme"));
        assertTrue(body.getValue().contains("/digest/unsubscribe?token=" + search.getDigestToken()),
            "the email must carry its own capability link");
        assertTrue(body.getValue().contains("pay not stated"),
            "an unpriced role says so rather than inventing a number");
    }

    @Test
    void aSearchWithNoNewPostingsIsNotIncludedInTheEmail() {
        User user = createUser("digest.quiet@example.com", true);
        SavedSearch quiet = saveSearch(user, "Quiet", null);
        quiet.setCreatedAt(LocalDateTime.now().minusDays(3));
        quiet.setLastDigestAt(LocalDateTime.now().minusHours(1));
        savedSearchRepository.save(quiet);
        insertJob("Already Emailed Engineer", LocalDateTime.now().minusDays(2));

        assertTrue(digestService.collect(user.getId(), List.of(quiet)).isEmpty());

        SavedSearchDigestService.DigestRunResult run = digestService.sendDue();
        assertEquals(0, run.usersEmailed());
        assertEquals(0, run.usersSkipped());
    }

    private SavedSearch saveSearch(User user, String name, LocalDateTime lastDigestAt) {
        return savedSearchRepository.save(SavedSearch.builder()
            .userId(user.getId())
            .name(name)
            .query("Ranking")
            .digestEnabled(true)
            .digestToken(UUID.randomUUID().toString())
            .lastDigestAt(lastDigestAt)
            .createdAt(LocalDateTime.now().minusDays(1))
            .build());
    }

    private SourcedJob insertJob(String title, LocalDateTime postedAt) {
        String externalId = UUID.randomUUID().toString();
        return sourcedJobRepository.save(SourcedJob.builder()
            .provider("greenhouse")
            .externalId(externalId)
            .board("digest-test")
            .company("Acme")
            .title(title)
            .location("Remote")
            .jobUrl("https://example.com/jobs/" + externalId)
            .description("Ranking and retrieval.")
            .employmentType("Full-time")
            .remote(true)
            .postedAt(postedAt)
            .firstSeenAt(LocalDateTime.now())
            .lastSeenAt(LocalDateTime.now())
            .active(true)
            .build());
    }

    private User createUser(String email, boolean verified) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Digest Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(verified)
            .build());
    }
}
