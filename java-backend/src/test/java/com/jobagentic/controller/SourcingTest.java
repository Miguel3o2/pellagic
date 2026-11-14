package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.SourcedJob;
import com.jobagentic.model.SourcedJobMatch;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.model.User;
import com.jobagentic.repository.SourcedJobMatchRepository;
import com.jobagentic.repository.SourcedJobRepository;
import com.jobagentic.repository.TrackedJobRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The sourcing API: reading the feed, saving one role with a real score, and
 * the bounded match run that feeds automation without flooding the tracker.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class SourcingTest {

    private static final String RESUME = """
        Priya Raman
        priya@example.com

        EXPERIENCE
        Staff Machine Learning Engineer, Search
        - 8 years building ranking and retrieval systems with Python, PyTorch, Spark, SQL, AWS, Kubernetes, MLflow.
        - Built LLM, RAG, embeddings, A/B testing, feature stores and MLOps for 42M weekly queries.

        SKILLS
        Python, PyTorch, Spark, SQL, AWS, Kubernetes, MLflow, LLM, RAG, embeddings, A/B testing, feature stores, MLOps.

        EDUCATION
        BS Computer Science, 2016
        """;

    private static final String STRONG_DESCRIPTION = """
        Staff Machine Learning Engineer, Search.
        Build ranking and retrieval systems with Python, PyTorch, Spark, SQL, AWS, Kubernetes and MLflow.
        Work on LLM, RAG, embeddings, A/B testing, feature stores and MLOps. 8+ years.
        """;

    private static final String WEAK_DESCRIPTION = """
        Line cook.
        Prepare food, manage a station and keep the kitchen clean.
        Knife skills and food safety. 3 years.
        """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SourcedJobRepository sourcedJobRepository;

    @Autowired
    private SourcedJobMatchRepository sourcedJobMatchRepository;

    @Autowired
    private TrackedJobRepository trackedJobRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JWTService jwtService;

    @BeforeEach
    void clearSourcingTables() {
        // The feed is shared by every account, so each test starts from its own
        // rows rather than inheriting the postings another test inserted.
        sourcedJobMatchRepository.deleteAll();
        sourcedJobRepository.deleteAll();
    }

    @Test
    void sourcingRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/sourcing/jobs")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/sourcing/refresh")).andExpect(status().isUnauthorized());
    }

    @Test
    void savingASourcedRoleWithoutAResumeIsRefused() throws Exception {
        User user = createLocalUser("sourcing.noresume@example.com");
        SourcedJob job = insertJob("greenhouse", "Staff ML Engineer", STRONG_DESCRIPTION);

        mockMvc.perform(post("/api/sourcing/jobs/" + job.getId() + "/save")
                .header("Authorization", bearer(user)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("resume")));

        assertEquals(0, trackedJobRepository.countByUserId(user.getId()));
    }

    @Test
    void statusSaysWhetherMatchingHasAResume() throws Exception {
        User user = createLocalUser("sourcing.status.resume@example.com");
        String bearer = bearer(user);

        mockMvc.perform(get("/api/sourcing/status")
                .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasResume").value(false));

        saveResume(bearer);

        mockMvc.perform(get("/api/sourcing/status")
                .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasResume").value(true));
    }

    @Test
    void savingASourcedRoleScoresItAndPutsItInTheTracker() throws Exception {
        User user = createLocalUser("sourcing.save@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        SourcedJob job = insertJob("greenhouse", "Staff ML Engineer", STRONG_DESCRIPTION);

        String response = mockMvc.perform(post("/api/sourcing/jobs/" + job.getId() + "/save")
                .header("Authorization", bearer))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.created").value(true))
            .andExpect(jsonPath("$.sourcedJobId").value(job.getId()))
            .andExpect(jsonPath("$.job.source").value("SOURCED"))
            .andExpect(jsonPath("$.job.overall").value(notNullValue()))
            .andExpect(jsonPath("$.job.hasReport").value(true))
            .andReturn().getResponse().getContentAsString();

        long trackerId = objectMapper.readTree(response).path("job").path("id").asLong();
        TrackedJob stored = trackedJobRepository.findByIdAndUserId(trackerId, user.getId()).orElseThrow();
        assertEquals("SOURCED", stored.getSource());
        assertEquals("SAVED", stored.getStatus());
        assertNotNull(stored.getReportJson());
        assertTrue(stored.getOverall() > 0);

        SourcedJobMatch match = sourcedJobMatchRepository
            .findByUserIdAndSourcedJobId(user.getId(), job.getId()).orElseThrow();
        assertEquals("SAVED", match.getStatus());
        assertEquals(trackerId, match.getTrackedJobId());

        // The feed now says the role is saved and links to the tracker row.
        mockMvc.perform(get("/api/sourcing/jobs/" + job.getId())
                .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.job.saved").value(true))
            .andExpect(jsonPath("$.job.matchStatus").value("SAVED"))
            .andExpect(jsonPath("$.job.trackedJobId").value(trackerId));
    }

    @Test
    void matchSavesStrongRolesAndRemembersTheWeakOnes() throws Exception {
        User user = createLocalUser("sourcing.match@example.com");
        String bearer = bearer(user);
        saveResume(bearer);

        SourcedJob strong = insertJob("greenhouse", "Staff Machine Learning Engineer", STRONG_DESCRIPTION,
            LocalDateTime.now().plusHours(2));
        SourcedJob weak = insertJob("greenhouse", "Line Cook", WEAK_DESCRIPTION,
            LocalDateTime.now().plusHours(1));

        mockMvc.perform(post("/api/sourcing/match")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"limit\":10,\"minOverall\":70}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.considered").value(2))
            .andExpect(jsonPath("$.saved").value(1))
            .andExpect(jsonPath("$.skipped").value(1))
            .andExpect(jsonPath("$.failed").value(0))
            .andExpect(jsonPath("$.remainingUnmatched").value(0));

        assertEquals(1, trackedJobRepository.countByUserId(user.getId()));
        assertEquals("SAVED", sourcedJobMatchRepository
            .findByUserIdAndSourcedJobId(user.getId(), strong.getId()).orElseThrow().getStatus());
        assertEquals("SKIPPED", sourcedJobMatchRepository
            .findByUserIdAndSourcedJobId(user.getId(), weak.getId()).orElseThrow().getStatus());

        // The skip is remembered: a second run has nothing new to score.
        mockMvc.perform(post("/api/sourcing/match")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.considered").value(0))
            .andExpect(jsonPath("$.saved").value(0));

        // A new resume is a reason to look again. Only the skip is forgotten.
        mockMvc.perform(post("/api/sourcing/match")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rescoreSkipped\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.considered").value(1))
            .andExpect(jsonPath("$.saved").value(0))
            .andExpect(jsonPath("$.skipped").value(1));

        assertEquals(1, trackedJobRepository.countByUserId(user.getId()),
            "re-scoring a skip must not duplicate the role that was saved");
    }

    @Test
    void aTitleInAnotherFamilyIsSkippedEvenWhenTheScoreClearsTheThreshold() throws Exception {
        User user = createLocalUser("sourcing.family@example.com");
        String bearer = bearer(user);
        saveResume(bearer);
        SourcedJob product = insertJob("greenhouse", "Product Manager, Radar", STRONG_DESCRIPTION);

        mockMvc.perform(post("/api/sourcing/match")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"limit\":10,\"minOverall\":0}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.considered").value(1))
            .andExpect(jsonPath("$.saved").value(0))
            .andExpect(jsonPath("$.skipped").value(1));

        SourcedJobMatch match = sourcedJobMatchRepository
            .findByUserIdAndSourcedJobId(user.getId(), product.getId()).orElseThrow();
        assertEquals("SKIPPED", match.getStatus());
        assertTrue(match.getReason().contains("title reads as product"),
            "the skip reason should name the role family, not hide it: " + match.getReason());
        assertEquals(0, trackedJobRepository.countByUserId(user.getId()));
    }

    @Test
    void theFeedSearchesTitlesAndFiltersByProvider() throws Exception {
        User user = createLocalUser("sourcing.feed@example.com");
        insertJob("greenhouse", "Ranking Engineer", "Ranking and retrieval.");
        insertJob("lever", "Line Cook", "Kitchen.");

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer(user))
                .param("q", "ranking")
                .param("provider", "greenhouse"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items", hasSize(1)))
            .andExpect(jsonPath("$.items[0].title").value("Ranking Engineer"))
            .andExpect(jsonPath("$.items[0].provider").value("greenhouse"));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer(user))
                .param("provider", "lever"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].title").value("Line Cook"));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer(user))
                .param("provider", "monster"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void theFeedFiltersByLocationWorkModeAndAge() throws Exception {
        User user = createLocalUser("sourcing.filters@example.com");
        String bearer = bearer(user);
        LocalDateTime now = LocalDateTime.now();
        insertJob("greenhouse", "Remote Ranking Engineer", "Ranking.", "Remote - US", true, now);
        insertJob("greenhouse", "Hybrid Ranking Engineer", "Ranking.", "New York, NY (Hybrid)", false,
            now.minusDays(3));
        insertJob("greenhouse", "London Ranking Engineer", "Ranking.", "London, UK", false,
            now.minusDays(40));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer)
                .param("location", "new york"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].title").value("Hybrid Ranking Engineer"))
            .andExpect(jsonPath("$.items[0].workMode").value("HYBRID"));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer)
                .param("workMode", "REMOTE"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].title").value("Remote Ranking Engineer"))
            .andExpect(jsonPath("$.items[0].workMode").value("REMOTE"));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer)
                .param("workMode", "ONSITE"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].title").value("London Ranking Engineer"));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer)
                .param("postedWithinDays", "7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(2));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer)
                .param("workMode", "MOON"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void theFeedFiltersByStatedSalaryWithinOneCurrency() throws Exception {
        User user = createLocalUser("sourcing.salary@example.com");
        String bearer = bearer(user);
        insertPaidJob("greenhouse", "Paid Ranking Engineer", "GBP",
            new BigDecimal("60000"), new BigDecimal("60000"));
        insertPaidJob("lever", "Euro Ranking Engineer", "EUR",
            new BigDecimal("60000"), new BigDecimal("60000"));
        insertJob("ashby", "Unpriced Ranking Engineer", "Ranking.");

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer)
                .param("minSalary", "55000")
                .param("salaryCurrency", "GBP"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].title").value("Paid Ranking Engineer"))
            .andExpect(jsonPath("$.items[0].salaryCurrency").value("GBP"))
            .andExpect(jsonPath("$.items[0].salaryAnnualMin").value(60000.0));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer)
                .param("salaryOnly", "true"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(2));

        mockMvc.perform(get("/api/sourcing/jobs")
                .header("Authorization", bearer)
                .param("minSalary", "55000"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void aMissingPostingIsNotFoundRatherThanSilentlyEmpty() throws Exception {
        User user = createLocalUser("sourcing.missing@example.com");
        mockMvc.perform(get("/api/sourcing/jobs/999999")
                .header("Authorization", bearer(user)))
            .andExpect(status().isNotFound());
    }

    private SourcedJob insertJob(String provider, String title, String description) {
        return insertJob(provider, title, description, LocalDateTime.now());
    }

    /** A posting with a stated annual range, so the salary filter has a fact to read. */
    @Test
    void reportingAPostingHidesItForThatAccountOnlyAndUndoRestoresIt() throws Exception {
        User reporter = createLocalUser("sourcing.report.one@example.com");
        User other = createLocalUser("sourcing.report.two@example.com");
        String title = "Report Probe " + UUID.randomUUID();
        SourcedJob job = insertJob("greenhouse", title, STRONG_DESCRIPTION, LocalDateTime.now());

        // Both accounts see it to begin with.
        mockMvc.perform(get("/api/sourcing/jobs")
                .param("q", title)
                .header("Authorization", bearer(reporter)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(post("/api/sourcing/jobs/" + job.getId() + "/report-expired")
                .header("Authorization", bearer(reporter)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ok").value(true));

        mockMvc.perform(get("/api/sourcing/jobs")
                .param("q", title)
                .header("Authorization", bearer(reporter)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(0));

        // The other account's feed is untouched: one report is not evidence
        // that a posting closed for everyone.
        mockMvc.perform(get("/api/sourcing/jobs")
                .param("q", title)
                .header("Authorization", bearer(other)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(get("/api/sourcing/jobs/" + job.getId())
                .header("Authorization", bearer(reporter)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.reportedExpired").value(true));

        mockMvc.perform(delete("/api/sourcing/jobs/" + job.getId() + "/report-expired")
                .header("Authorization", bearer(reporter)))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/sourcing/jobs")
                .param("q", title)
                .header("Authorization", bearer(reporter)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(post("/api/sourcing/jobs/999999999/report-expired")
                .header("Authorization", bearer(reporter)))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/sourcing/jobs/" + job.getId() + "/report-expired"))
            .andExpect(status().isUnauthorized());
    }

    private SourcedJob insertPaidJob(String provider,
                                     String title,
                                     String currency,
                                     BigDecimal min,
                                     BigDecimal max) {
        LocalDateTime now = LocalDateTime.now();
        String externalId = UUID.randomUUID().toString();
        return sourcedJobRepository.save(SourcedJob.builder()
            .provider(provider)
            .externalId(externalId)
            .board("test-board")
            .company("Acme")
            .title(title)
            .location("Remote")
            .jobUrl("https://example.com/jobs/" + externalId)
            .description("Ranking.")
            .department("Engineering")
            .employmentType("Full-time")
            .remote(true)
            .salaryMin(min)
            .salaryMax(max)
            .salaryCurrency(currency)
            .salaryPeriod("YEAR")
            .salaryAnnualMin(min)
            .salaryAnnualMax(max)
            .postedAt(now)
            .firstSeenAt(now)
            .lastSeenAt(now)
            .active(true)
            .build());
    }

    private SourcedJob insertJob(String provider, String title, String description, LocalDateTime postedAt) {
        return insertJob(provider, title, description, "Remote", true, postedAt);
    }

    private SourcedJob insertJob(String provider,
                                 String title,
                                 String description,
                                 String location,
                                 boolean remote,
                                 LocalDateTime postedAt) {
        LocalDateTime now = LocalDateTime.now();
        String externalId = UUID.randomUUID().toString();
        return sourcedJobRepository.save(SourcedJob.builder()
            .provider(provider)
            .externalId(externalId)
            .board("test-board")
            .company("Acme")
            .title(title)
            .location(location)
            .jobUrl("https://example.com/jobs/" + externalId)
            .description(description)
            .department("Engineering")
            .employmentType("Full-time")
            .remote(remote)
            .postedAt(postedAt)
            .firstSeenAt(now)
            .lastSeenAt(now)
            .active(true)
            .build());
    }

    private void saveResume(String bearer) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "priya-raman.txt");
        body.put("content", RESUME);
        mockMvc.perform(post("/api/resumes")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated());
    }

    private User createLocalUser(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Sourcing Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }
}
