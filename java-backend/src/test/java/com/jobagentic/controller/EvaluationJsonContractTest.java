package com.jobagentic.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The report is consumed by a TypeScript client that declares these fields as
 * lower-case unions and styles the keyword chips with the status itself
 * ({@code .chip.missing}). Spring would otherwise write the Java constant names,
 * which makes the verdict band render empty and every chip lose its colour, so
 * the casing is part of the API contract rather than a detail.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class EvaluationJsonContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JWTService jwtService;

    @Test
    void reportEnumsAreSerializedInLowerCase() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/evaluate")
                .header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestJson()))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode report = objectMapper.readTree(result.getResponse().getContentAsString());

        assertFalse(report.has("reranker"), "the optional sidecar is off by default and must not add a field");

        String verdict = report.get("verdict").asText();
        assertTrue(
            verdict.equals("strong") || verdict.equals("good")
                || verdict.equals("fair") || verdict.equals("weak"),
            "verdict must be one of the lower-case bands the client knows: " + verdict);

        assertEquals(5, report.get("axes").size(), "five axes are always returned");
        for (JsonNode axis : report.get("axes")) {
            String key = axis.get("key").asText();
            assertEquals(key.toLowerCase(), key, "axis key must be lower-case: " + key);
        }

        assertFalse(report.get("keywords").isEmpty(), "the posting requires terms, so keywords are returned");
        for (JsonNode keyword : report.get("keywords")) {
            String status = keyword.get("status").asText();
            assertEquals(status.toLowerCase(), status, "keyword status must be lower-case: " + status);
            assertTrue(status.equals("missing") || status.equals("partial") || status.equals("matched"),
                "status must be a known band: " + status);
        }

        // The one term the posting asks for and the resume lacks must be reported
        // as a gap, not quietly dropped or counted as a hit.
        boolean kubernetesMissing = false;
        for (JsonNode keyword : report.get("keywords")) {
            if (keyword.get("term").asText().equalsIgnoreCase("kubernetes")) {
                kubernetesMissing = keyword.get("status").asText().equals("missing");
            }
        }
        assertTrue(kubernetesMissing, "kubernetes is not on the resume and must come back as missing");
    }

    private String bearer() {
        User user = userRepository.save(User.builder()
            .email("json.contract@example.com")
            .name("Contract Owner")
            .provider("LOCAL")
            .passwordHash("$2a$10$notarealhashnotarealhashnotarealhashnotarealhashnotarealha")
            .emailVerified(true)
            .build());
        return "Bearer " + jwtService.generateToken(user);
    }

    private String requestJson() throws Exception {
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("id", "contract-job");
        job.put("company", "Contract Co");
        job.put("title", "Staff Machine Learning Engineer");
        job.put("location", "Remote");
        job.put("type", "Full-time");
        job.put("seniority", "Staff");
        job.put("domain", "Search");
        job.put("posted", "1d ago");
        job.put("salary", "$200k");
        job.put("description",
            "We are hiring a staff engineer for our search ranking team. You will own retrieval, "
                + "reranking and evaluation. Required: Python, PyTorch, SQL, ranking, retrieval. "
                + "Nice to have: Kubernetes. We value LLM experience.");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resumeName", "contract.txt");
        body.put("resumeText",
            "Staff Machine Learning Engineer\n"
                + "EXPERIENCE\n"
                + "• Owned search ranking and retrieval for 40M queries in Python and PyTorch.\n"
                + "• Built the evaluation harness and the SQL feature store behind it.\n"
                + "• Fine-tuned LLMs for catalog QA.\n"
                + "EDUCATION\nBSc Computer Science\n");
        body.put("job", job);

        return objectMapper.writeValueAsString(body);
    }
}
