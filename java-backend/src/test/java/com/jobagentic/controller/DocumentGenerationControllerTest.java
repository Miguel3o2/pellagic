package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The document endpoints take text from the browser and hand it to PDFBox or
 * POI. Their inputs are bounded, and the PDF path explains an encoding failure
 * instead of returning a generic 500.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
class DocumentGenerationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void aResumeProducesAPdf() throws Exception {
        mockMvc.perform(post("/api/generate-pdf")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "resumeText", "ALEX DOE\nalex@example.com\n\nEXPERIENCE\nBuilt systems.",
                    "resumeName", "alex-doe"))))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_PDF))
            .andExpect(result -> assertThat(result.getResponse().getContentAsByteArray()).isNotEmpty());
    }

    @Test
    void aResumeProducesADocx() throws Exception {
        mockMvc.perform(post("/api/generate-docx")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "resumeText", "ALEX DOE\nalex@example.com\n\nEXPERIENCE\nBuilt systems.",
                    "resumeName", "alex-doe"))))
            .andExpect(status().isOk())
            .andExpect(content().contentType(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
    }

    @Test
    void blankTextIsRejected() throws Exception {
        mockMvc.perform(post("/api/generate-pdf")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resumeText\":\"   \"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void oversizedTextIsRejectedBeforeGeneration() throws Exception {
        mockMvc.perform(post("/api/generate-docx")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "resumeText", "x".repeat(100_001)))))
            .andExpect(status().isBadRequest());
    }

    @Test
    void aCharacterThePdfFontCannotEncodeIsExplained() throws Exception {
        mockMvc.perform(post("/api/generate-pdf")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "resumeText", "ALEX DOE\nBuilt a service 😀"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("cannot encode")));
    }
}
