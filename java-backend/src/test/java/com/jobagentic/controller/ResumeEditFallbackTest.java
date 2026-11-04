package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.EditorTier;
import com.jobagentic.service.AIResumeEditor;
import com.jobagentic.service.KeywordEffectivenessService;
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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The AI endpoint does not hand the model's answer straight to the browser. It
 * is checked first, and a draft that rewrites the resume without marking what it
 * changed is replaced by the automatic editor's work — with a note saying so.
 *
 * <p>The model is stubbed here, because the point is the wiring around it: what
 * the user receives when a provider misbehaves, on a connection where no provider
 * exists to misbehave.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
class ResumeEditFallbackTest {

    private static final String RESUME = """
        PRIYA RAMAN
        priya.raman@example.com

        EXPERIENCE
        Machine Learning Engineer, Lumen Labs, 2021 - 2025
        - Packaged the inference service as a Docker image the platform team deployed.

        SKILLS
        Python, Docker
        """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AIResumeEditor aiResumeEditor;

    @MockitoBean
    private KeywordEffectivenessService keywordEffectivenessService;

    @BeforeEach
    void allowEveryKeywordByDefault() {
        when(keywordEffectivenessService.confidence(anyString(), anyBoolean())).thenAnswer(invocation -> {
            boolean implicitSupport = invocation.getArgument(1);
            return implicitSupport ? verified() : omitted();
        });
    }

    private Map<String, Object> body(boolean withJob) {
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("id", "test-role");
        job.put("company", "Northwind");
        job.put("title", "Senior Machine Learning Engineer");
        job.put("seniority", "Senior");
        job.put("domain", "Search");
        job.put("description", "We need Kubernetes and Terraform for this ranking role.");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("originalResume", RESUME);
        body.put("resumeName", "priya-raman.txt");
        // Terraform has no adjacent evidence; Kubernetes is a related term from
        // the report's PARTIAL bucket. The endpoint must treat them differently.
        body.put("missingSkills", List.of("Terraform"));
        body.put("partialSkills", List.of("Kubernetes"));
        body.put("jobDescription", job.get("description"));
        if (withJob) {
            body.put("job", job);
        }
        return body;
    }

    private static KeywordEffectivenessService.Confidence verified() {
        return new KeywordEffectivenessService.Confidence(
            EditorTier.VERIFIED, 25, 8.0, 12, 13, 20, 5, 3.0,
            "The evidence gate passed: 25 samples, 12 matched, 13 missing, lift +8.0."
        );
    }

    private static KeywordEffectivenessService.Confidence suggested() {
        return new KeywordEffectivenessService.Confidence(
            EditorTier.SUGGESTED, 0, null, 0, 0, 20, 5, 3.0,
            "No consented samples yet. Offered as an unvalidated suggestion; it does not change the match score."
        );
    }

    private static KeywordEffectivenessService.Confidence omitted() {
        return new KeywordEffectivenessService.Confidence(
            EditorTier.OMITTED, 0, null, 0, 0, 20, 5, 3.0,
            "The resume has no adjacent evidence for this term, so the editor will not suggest it."
        );
    }

    @Test
    void aDraftThatRewritesTheResumeIsDiscardedAndReplaced() throws Exception {
        // Exactly the failure the guard exists for: the skill is bracketed, the
        // invented work around it is not, and a line the resume had is gone.
        when(aiResumeEditor.editResumeWithMissingSkills(anyString(), any(), anyString())).thenReturn("""
            **PRIYA RAMAN**

            ### EXPERIENCE

            - Packaged the inference service as a Docker image; deployed the service on a Kubernetes \
            [Kubernetes] cluster using Helm charts, with infrastructure provisioned via Terraform [Terraform].

            SKILLS
            Python, Docker, [Kubernetes], [Terraform]
            """);

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fallback").value(true))
            .andExpect(jsonPath("$.note", containsString("discarded")))
            .andExpect(jsonPath("$.editedResume", not(containsString("Helm"))))
            .andExpect(jsonPath("$.editedResume", containsString("PRIYA RAMAN")));
    }

    @Test
    void theModelIsNotCalledWhenNoTermReachesSuggestedOrVerified() throws Exception {
        when(keywordEffectivenessService.confidence(anyString(), anyBoolean())).thenReturn(omitted());

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fallback").value(true))
            .andExpect(jsonPath("$.note", containsString("suggested or verified")))
            .andExpect(jsonPath("$.effectiveSkills").isEmpty())
            .andExpect(jsonPath("$.verifiedSkills").isEmpty())
            .andExpect(jsonPath("$.suggestedSkills").isEmpty())
            .andExpect(jsonPath("$.omittedSkills", hasSize(2)))
            .andExpect(jsonPath("$.recommendations", hasSize(2)))
            .andExpect(jsonPath("$.editedResume", containsString("PRIYA RAMAN")));

        verify(aiResumeEditor, never()).editResumeWithMissingSkills(anyString(), any(), anyString());
    }

    @Test
    void termsWithoutAdjacentEvidenceAreOmittedWithAnHonestNote() throws Exception {
        Map<String, Object> request = body(true);
        request.put("missingSkills", List.of("Kubernetes", "Terraform"));
        request.remove("partialSkills");
        when(keywordEffectivenessService.confidence(anyString(), anyBoolean())).thenReturn(omitted());

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fallback").value(true))
            .andExpect(jsonPath("$.note", containsString("adjacent evidence")))
            .andExpect(jsonPath("$.omittedSkills", hasSize(2)));

        verify(aiResumeEditor, never()).editResumeWithMissingSkills(anyString(), any(), anyString());
    }

    @Test
    void onlyEditableTierTermsAreSentToTheModel() throws Exception {
        when(keywordEffectivenessService.confidence("Kubernetes", true)).thenReturn(verified());
        when(keywordEffectivenessService.confidence("Terraform", false)).thenReturn(omitted());
        when(aiResumeEditor.editResumeWithMissingSkills(anyString(), any(), anyString())).thenReturn(
            RESUME.replace("Docker image the platform team deployed.",
                "Docker image [and deployed it to Kubernetes] the platform team deployed."));

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.effectiveSkills", hasSize(1)))
            .andExpect(jsonPath("$.effectiveSkills[0]").value("Kubernetes"))
            .andExpect(jsonPath("$.verifiedSkills[0]").value("Kubernetes"))
            .andExpect(jsonPath("$.suggestedSkills").isEmpty())
            .andExpect(jsonPath("$.recommendations[1].keyword").value("Kubernetes"))
            .andExpect(jsonPath("$.recommendations[1].tier").value("VERIFIED"))
            .andExpect(jsonPath("$.recommendations[1].scoreImpact").value(8.0))
            .andExpect(jsonPath("$.recommendations[1].label", containsString("High-Impact Addition")))
            .andExpect(jsonPath("$.skippedSkills", hasSize(1)))
            .andExpect(jsonPath("$.skippedSkills[0]").value("Terraform"))
            .andExpect(jsonPath("$.omittedSkills[0]").value("Terraform"))
            .andExpect(jsonPath("$.note", containsString("verified keywords")))
            .andExpect(jsonPath("$.note", not(containsString("Terraform"))));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> skills = ArgumentCaptor.forClass(List.class);
        verify(aiResumeEditor).editResumeWithMissingSkills(anyString(), skills.capture(), anyString());
        assertThat(skills.getValue()).containsExactly("Kubernetes");
    }

    @Test
    void coldStartSuggestionsAreSentToTheModelWithoutScoreImpact() throws Exception {
        when(keywordEffectivenessService.confidence("Kubernetes", true)).thenReturn(suggested());
        when(aiResumeEditor.editResumeWithMissingSkills(anyString(), any(), anyString())).thenReturn(
            RESUME.replace("Docker image the platform team deployed.",
                "Docker image [and deployed it to Kubernetes] the platform team deployed."));

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fallback").doesNotExist())
            .andExpect(jsonPath("$.coldStart").value(true))
            .andExpect(jsonPath("$.verifiedSkills").isEmpty())
            .andExpect(jsonPath("$.suggestedSkills[0]").value("Kubernetes"))
            .andExpect(jsonPath("$.recommendations[1].keyword").value("Kubernetes"))
            .andExpect(jsonPath("$.recommendations[1].tier").value("SUGGESTED"))
            .andExpect(jsonPath("$.recommendations[1].scoreImpact").value(0.0))
            .andExpect(jsonPath("$.recommendations[1].label", containsString("Unvalidated")))
            .andExpect(jsonPath("$.recommendations[1].bracketedAddition")
                .value("[and deployed it to Kubernetes]"))
            .andExpect(jsonPath("$.note", containsString("do not change the match score")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> skills = ArgumentCaptor.forClass(List.class);
        verify(aiResumeEditor).editResumeWithMissingSkills(anyString(), skills.capture(), anyString());
        assertThat(skills.getValue()).containsExactly("Kubernetes");
    }

    @Test
    void aDraftThatOnlyAddsIsPassedThrough() throws Exception {
        when(aiResumeEditor.editResumeWithMissingSkills(anyString(), any(), anyString())).thenReturn(
            RESUME.replace("Docker image the platform team deployed.",
                "Docker image [and deployed it to Kubernetes] the platform team deployed."));

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fallback").doesNotExist())
            .andExpect(jsonPath("$.editedResume", containsString("[and deployed it to Kubernetes]")));
    }

    @Test
    void markdownIsStrippedBeforeTheDraftIsReturned() throws Exception {
        when(aiResumeEditor.editResumeWithMissingSkills(anyString(), any(), anyString())).thenReturn(
            RESUME.replace("PRIYA RAMAN", "**PRIYA RAMAN**")
                .replace("EXPERIENCE", "### EXPERIENCE")
                .replace("Docker image the platform team deployed.",
                    "Docker image [and deployed it to Kubernetes] the platform team deployed."));

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.editedResume", containsString("PRIYA RAMAN")))
            .andExpect(jsonPath("$.editedResume", not(containsString("**"))))
            .andExpect(jsonPath("$.editedResume", not(containsString("###"))));
    }

    @Test
    void theFallbackStillWorksWhenTheCallerSentNoPosting() throws Exception {
        when(aiResumeEditor.editResumeWithMissingSkills(anyString(), any(), anyString()))
            .thenReturn("- entirely new prose that the resume never contained.");

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body(false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fallback").value(true))
            .andExpect(jsonPath("$.editedResume", not(containsString("entirely new prose"))));
    }

    @Test
    void missingRequiredFieldsAreRejectedBeforeTheProvider() throws Exception {
        Map<String, Object> request = body(true);
        request.remove("originalResume");

        mockMvc.perform(post("/api/edit-resume")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void suggestionsReportUnavailableWhenTheProviderIsOff() throws Exception {
        when(aiResumeEditor.suggestResumeImprovements(anyString(), anyString()))
            .thenThrow(new IllegalStateException("The AI editor is switched off."));

        mockMvc.perform(post("/api/improve-suggestions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "resume", RESUME,
                    "jobDescription", "We need Kubernetes and Terraform."))))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error").value("AI editor unavailable"));
    }

    @Test
    void suggestionsRequireBothDocuments() throws Exception {
        mockMvc.perform(post("/api/improve-suggestions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resume\":\"only a resume\"}"))
            .andExpect(status().isBadRequest());
    }
}
