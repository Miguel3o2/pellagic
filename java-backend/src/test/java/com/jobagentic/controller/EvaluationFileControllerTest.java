package com.jobagentic.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The multipart evaluation path parses the posting itself. A malformed or
 * invalid posting is the caller's mistake, so it is a 400 that names the field,
 * not a 500 from deep inside the scorer.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
class EvaluationFileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private MockMultipartFile file() {
        return new MockMultipartFile(
            "resumeFile", "resume.pdf", "application/pdf", "not a pdf".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void malformedJobJsonIsABadRequest() throws Exception {
        mockMvc.perform(multipart("/api/evaluate/file")
                .file(file())
                .param("resumeName", "resume.pdf")
                .param("job", "{"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Invalid job posting"))
            .andExpect(jsonPath("$.message", containsString("valid JSON")));
    }

    @Test
    void aPostingWithoutADescriptionIsABadRequest() throws Exception {
        mockMvc.perform(multipart("/api/evaluate/file")
                .file(file())
                .param("resumeName", "resume.pdf")
                .param("job", "{\"title\":\"Engineer\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Invalid job posting"))
            .andExpect(jsonPath("$.message", containsString("description")));
    }

    @Test
    void aResumeNameLongerThanTheColumnIsABadRequest() throws Exception {
        mockMvc.perform(multipart("/api/evaluate/file")
                .file(file())
                .param("resumeName", "x".repeat(256))
                .param("job", "{\"description\":\"Build systems.\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Resume name is required"));
    }
}
