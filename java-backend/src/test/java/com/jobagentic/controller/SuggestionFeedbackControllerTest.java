package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.dto.SuggestionFeedbackRequest;
import com.jobagentic.model.SuggestionFeedbackAction;
import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.JWTService;
import com.jobagentic.service.ResumeCorpusStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The feedback endpoint is authenticated and consent-gated. It must never accept
 * a term the editor could not have suggested, and it must keep the feedback
 * stream separate from the score-lift observations.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class SuggestionFeedbackControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JWTService jwtService;

    @MockitoBean
    private ResumeCorpusStore resumeCorpusStore;

    @BeforeEach
    void storeIsConfigured() {
        when(resumeCorpusStore.isEnabled()).thenReturn(true);
        when(resumeCorpusStore.recordSuggestionFeedback(anyString(), any(SuggestionFeedbackRequest.class)))
            .thenReturn(2);
    }

    @Test
    void recordsConsentedFeedbackForTheAuthenticatedAccount() throws Exception {
        User user = user("feedback-owner@example.com");

        mockMvc.perform(post("/api/edit-resume/feedback")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body("ACCEPTED", "VERIFIED", true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.recorded").value(true))
            .andExpect(jsonPath("$.feedbackRows").value(2));

        ArgumentCaptor<SuggestionFeedbackRequest> captor =
            ArgumentCaptor.forClass(SuggestionFeedbackRequest.class);
        verify(resumeCorpusStore).recordSuggestionFeedback(
            eq(ResumeCorpusStore.subjectHash(user.getEmail())), captor.capture());

        SuggestionFeedbackRequest captured = captor.getValue();
        assertThat(captured.isConsentToTraining()).isTrue();
        assertThat(captured.getAction()).isEqualTo(SuggestionFeedbackAction.ACCEPTED);
        assertThat(captured.getRecommendations()).hasSize(1);
        assertThat(captured.getRecommendations().get(0).getKeyword()).isEqualTo("Kubernetes");
        assertThat(captured.getRecommendations().get(0).getSampleSize()).isEqualTo(25);
        assertThat(captured.getRecommendations().get(0).getObservedLift()).isEqualTo(8.0);
        assertThat(captured.getJobTitle()).isEqualTo("Senior Machine Learning Engineer");
    }

    @Test
    void refusesAnonymousFeedback() throws Exception {
        mockMvc.perform(post("/api/edit-resume/feedback")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body("ACCEPTED", "VERIFIED", true))))
            .andExpect(status().isUnauthorized());

        verify(resumeCorpusStore, never())
            .recordSuggestionFeedback(anyString(), any(SuggestionFeedbackRequest.class));
    }

    @Test
    void refusesAFeedbackRowForATierTheEditorCouldNotSuggest() throws Exception {
        User user = user("feedback-matched@example.com");

        mockMvc.perform(post("/api/edit-resume/feedback")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body("ACCEPTED", "MATCHED", true))))
            .andExpect(status().isBadRequest());

        verify(resumeCorpusStore, never())
            .recordSuggestionFeedback(anyString(), any(SuggestionFeedbackRequest.class));
    }

    @Test
    void reportsThatUnconsentedFeedbackWasNotRecorded() throws Exception {
        when(resumeCorpusStore.recordSuggestionFeedback(anyString(), any(SuggestionFeedbackRequest.class)))
            .thenReturn(0);
        User user = user("feedback-no-consent@example.com");

        mockMvc.perform(post("/api/edit-resume/feedback")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body("REJECTED", "SUGGESTED", false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.recorded").value(false))
            .andExpect(jsonPath("$.reason").value("consent_required"));
    }

    @Test
    void rejectsAFeedbackBodyWithoutSuggestions() throws Exception {
        User user = user("feedback-empty@example.com");

        mockMvc.perform(post("/api/edit-resume/feedback")
                .header("Authorization", "Bearer " + jwtService.generateToken(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"ACCEPTED\",\"consentToTraining\":true,\"recommendations\":[]}"))
            .andExpect(status().isBadRequest());

        verify(resumeCorpusStore, never())
            .recordSuggestionFeedback(anyString(), any(SuggestionFeedbackRequest.class));
    }

    private User user(String email) {
        return userRepository.save(User.builder()
            .email(email)
            .provider("LOCAL")
            .emailVerified(true)
            .build());
    }

    private Map<String, Object> body(String action, String tier, boolean consent) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("keyword", "Kubernetes");
        item.put("tier", tier);
        item.put("sampleSize", 25);
        item.put("observedLift", 8.0);
        item.put("matchedSamples", 12);
        item.put("missingSamples", 13);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("action", action);
        body.put("consentToTraining", consent);
        body.put("jobTitle", "Senior Machine Learning Engineer");
        body.put("jobCompany", "Northwind");
        body.put("jobDomain", "Search");
        body.put("jobSeniority", "Senior");
        body.put("recommendations", List.of(item));
        return body;
    }
}
