package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.service.KeywordEffectivenessService;
import com.jobagentic.service.ResumeCorpusStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The evaluation endpoint may only hand a resume to the corpus store when the
 * request carries explicit consent. The store itself has the same check, but
 * this test pins the controller wiring: a future refactor that calls the store
 * unconditionally would fail here.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
class ResumeCorpusConsentTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ResumeCorpusStore resumeCorpusStore;

    @MockitoBean
    private KeywordEffectivenessService keywordEffectivenessService;

    @Test
    void storesWhenConsentIsTrue() throws Exception {
        when(resumeCorpusStore.store(any(), any(), anyString())).thenReturn(true);

        mockMvc.perform(post("/api/evaluate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(true))))
            .andExpect(status().isOk());

        verify(resumeCorpusStore).store(
            any(EvaluationRequest.class), any(EvaluationReport.class), eq("paste"));
    }

    @Test
    void doesNotStoreWhenConsentIsFalse() throws Exception {
        mockMvc.perform(post("/api/evaluate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(false))))
            .andExpect(status().isOk());

        verify(resumeCorpusStore, never()).store(any(), any(), anyString());
    }

    private Map<String, Object> body(boolean consent) {
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("title", "Senior Machine Learning Engineer");
        job.put("company", "Northwind");
        job.put("seniority", "Senior");
        job.put("domain", "Search");
        job.put("description", "We need Python, Docker, Kubernetes and Terraform for this ranking role.");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resumeText", """
            PRIYA RAMAN

            EXPERIENCE
            Machine Learning Engineer, Lumen Labs, 2021 - 2025
            - Packaged the inference service as a Docker image the platform team deployed.

            SKILLS
            Python, Docker
            """);
        body.put("resumeName", "priya-raman.txt");
        body.put("job", job);
        body.put("consentToTraining", consent);
        return body;
    }
}
