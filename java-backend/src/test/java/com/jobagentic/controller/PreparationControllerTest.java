package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.EvidenceRow;
import com.jobagentic.model.JobPosting;
import com.jobagentic.model.User;
import com.jobagentic.model.Verdict;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The two things built on top of a finished evaluation: the cover letter and the
 * interview questions. Their whole value is that they do not invent anything, so
 * that is what most of this covers.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class PreparationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JWTService jwtService;

    @Test
    void bothEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(post("/api/cover-letter").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/interview-prep").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void theLetterQuotesTheResumeRatherThanParaphrasingIt() throws Exception {
        User user = createLocalUser("prep.letter@example.com");

        String body = coverLetterBody("Priya Raman", supported(0));

        mockMvc.perform(post("/api/cover-letter")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk())
            // The requirement as the posting states it, and the resume line word for word.
            .andExpect(jsonPath("$.letter", containsString(SUPPORTED_REQUIREMENT)))
            .andExpect(jsonPath("$.letter", containsString(SUPPORTED_QUOTE)))
            .andExpect(jsonPath("$.letter", containsString("Atlas Search hiring team")))
            .andExpect(jsonPath("$.letter", containsString("Sincerely,\nPriya Raman")))
            .andExpect(jsonPath("$.grounding.length()").value(1))
            .andExpect(jsonPath("$.grounding[0].quote").value(SUPPORTED_QUOTE));
    }

    @Test
    void theLetterIsDatedTheDayItIsWritten() throws Exception {
        User user = createLocalUser("prep.date@example.com");

        String letter = draftLetter(user, coverLetterBody("Priya Raman", supported(0)));

        String today = LocalDate.now().getYear() + "";
        assertTrue(letter.contains(today), "a letter carries the date it was written: " + letter);
    }

    /** Without a name the letter shows a fill-in, not a made-up one. */
    @Test
    void anUnknownNameBecomesAVisibleFillIn() throws Exception {
        User user = createLocalUser("prep.noname@example.com");

        String letter = draftLetter(user, coverLetterBody(null, supported(0)));

        assertTrue(letter.contains("[your name]"), "the sign-off must be visibly incomplete: " + letter);
    }

    /**
     * The requirements nothing supports are reported, and kept out of the letter.
     * A letter is the applicant's argument; an audit of their own gaps belongs on
     * the screen, not in the thing they send.
     */
    @Test
    void unsupportedRequirementsAreReportedButNotClaimed() throws Exception {
        User user = createLocalUser("prep.omitted@example.com");
        String body = coverLetterBody("Priya Raman", supported(0), unsupported());

        mockMvc.perform(post("/api/cover-letter")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.letter", containsString(SUPPORTED_REQUIREMENT)))
            .andExpect(jsonPath("$.letter").value(not(containsString(UNSUPPORTED_REQUIREMENT))))
            .andExpect(jsonPath("$.omitted.length()").value(1))
            .andExpect(jsonPath("$.omitted[0]").value(UNSUPPORTED_REQUIREMENT))
            .andExpect(jsonPath("$.notes[2]", containsString("decide before you send it")));
    }

    /** With nothing matched, the letter says so instead of searching for filler. */
    @Test
    void withNothingMatchedTheLetterDoesNotPadItself() throws Exception {
        User user = createLocalUser("prep.empty@example.com");

        mockMvc.perform(post("/api/cover-letter")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(coverLetterBody("Priya Raman", unsupported())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.grounding.length()").value(0))
            .andExpect(jsonPath("$.letter").value(not(containsString(UNSUPPORTED_REQUIREMENT))))
            .andExpect(jsonPath("$.notes[2]", containsString("carries no evidence yet")));
    }

    @Test
    void aReportIsRequired() throws Exception {
        User user = createLocalUser("prep.noreport@example.com");

        mockMvc.perform(post("/api/cover-letter")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("A report is required")));

        mockMvc.perform(post("/api/interview-prep")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("A report is required")));
    }

    @Test
    void questionsFollowThePostingAndCarryItsReadinessVerdict() throws Exception {
        User user = createLocalUser("prep.questions@example.com");

        String response = mockMvc.perform(post("/api/interview-prep")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("report", report(evidence(supported(0), unsupported()))))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(2))
            .andExpect(jsonPath("$.questions[0].readiness").value("covered"))
            .andExpect(jsonPath("$.questions[0].evidence").value(SUPPORTED_QUOTE))
            .andExpect(jsonPath("$.questions[1].readiness").value("open"))
            .andExpect(jsonPath("$.questions[1].evidence").doesNotExist())
            // The posting line is echoed, so the framing can be checked against it.
            .andExpect(jsonPath("$.questions[1].requirement").value(UNSUPPORTED_REQUIREMENT))
            .andReturn().getResponse().getContentAsString();

        JsonNode questions = objectMapper.readTree(response).path("questions");

        // The posting's wording is the subject of the question, not spliced into
        // the prose: "the work you have done on mentor four engineers" is what
        // happens when a demand is dropped into the middle of a sentence.
        assertFalse(questions.get(1).path("question").asText().contains("mentor four engineers"),
            "the posting's own line is shown beside the question, not inside it: "
                + questions.get(1).path("question").asText());
    }

    /** Rotating frames: a sheet of six identical questions would be useless. */
    @Test
    void theFramesDoNotRepeatBackToBack() throws Exception {
        User user = createLocalUser("prep.frames@example.com");
        List<EvidenceRow> rows = List.of(
            supported(0), supported(1), supported(2), supported(3), supported(4));

        String response = mockMvc.perform(post("/api/interview-prep")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("report", report(rows)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(5))
            .andReturn().getResponse().getContentAsString();

        JsonNode questions = objectMapper.readTree(response).path("questions");
        for (int i = 1; i < questions.size(); i++) {
            assertFalse(
                questions.get(i).path("question").asText()
                    .equals(questions.get(i - 1).path("question").asText()),
                "two identical questions in a row");
        }
    }

    /** Same report in, same letter out — this is not a model, and must not drift. */
    @Test
    void theSameReportAlwaysGivesTheSameLetter() throws Exception {
        User user = createLocalUser("prep.stable@example.com");
        String body = coverLetterBody("Priya Raman", supported(0), supported(1));

        assertEquals(draftLetter(user, body), draftLetter(user, body));
    }

    /* ------------------------------------------------------------------ */

    private static final String SUPPORTED_REQUIREMENT = "Own retrieval and ranking for our jobs marketplace.";
    private static final String SUPPORTED_QUOTE = "Owned the ranking stack for the jobs feed and lifted NDCG@10 by 6.4%.";
    private static final String UNSUPPORTED_REQUIREMENT = "We are looking for someone who will mentor four engineers.";

    private EvidenceRow supported(int variation) {
        if (variation == 0) {
            return EvidenceRow.builder()
                .requirement(SUPPORTED_REQUIREMENT)
                .quote(SUPPORTED_QUOTE)
                .strength("strong")
                .build();
        }
        return EvidenceRow.builder()
            .requirement("Own retrieval and ranking for our jobs marketplace, variation " + variation + ".")
            .quote("Owned the ranking stack for the jobs feed, variation " + variation + ".")
            .strength("strong")
            .build();
    }

    private EvidenceRow unsupported() {
        return EvidenceRow.builder()
            .requirement(UNSUPPORTED_REQUIREMENT)
            .quote(null)
            .strength("none")
            .build();
    }

    private List<EvidenceRow> evidence(EvidenceRow... rows) {
        return List.of(rows);
    }


    private EvaluationReport report(List<EvidenceRow> evidence) {
        return EvaluationReport.builder()
            .id("atlas-staff-ml-1")
            .createdAt("2026-10-19T10:00:00.000Z")
            .job(JobPosting.builder()
                .id("atlas-staff-ml")
                .title("Staff Machine Learning Engineer")
                .company("Atlas Search")
                .location("San Francisco, CA")
                .type("Full-time")
                .seniority("Staff")
                .domain("ML")
                .description(SUPPORTED_REQUIREMENT + "\n" + UNSUPPORTED_REQUIREMENT)
                .build())
            .resumeName("priya-raman.txt")
            .overall(88)
            .confidence(71)
            .verdict(Verdict.STRONG)
            .axes(List.of())
            .keywords(List.of())
            .evidence(evidence)
            .ats(List.of())
            .actions(List.of())
            .notes(List.of("read me"))
            .build();
    }

    /** The letter fixture uses the exact requirement and quote the assertions look for. */
    private String coverLetterBody(String candidateName, EvidenceRow... rows) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("report", report(List.of(rows)));
        body.put("candidateName", candidateName);
        return json(body);
    }

    private String draftLetter(User user, String body) throws Exception {
        String response = mockMvc.perform(post("/api/cover-letter")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("letter").asText();
    }

    private User createLocalUser(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .name("Prep Owner")
            .provider("LOCAL")
            .passwordHash(passwordEncoder.encode("password-1234"))
            .emailVerified(true)
            .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    private String json(Map<String, ?> body) throws Exception {
        return objectMapper.writeValueAsString(new LinkedHashMap<>(body));
    }
}
