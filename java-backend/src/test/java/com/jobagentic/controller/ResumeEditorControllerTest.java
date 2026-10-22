package com.jobagentic.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
class ResumeEditorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void autoEditEndpointReturnsAnEditReport() throws Exception {
        String resume = "Alex Doe\n"
            + "alex@example.com  ·  Remote\n\n"
            + "SUMMARY\nEngineer with 6 years in production ML.\n\n"
            + "EXPERIENCE\n"
            + "Senior Engineer, Acme — 2019–Present\n"
            + "• Built ranking services in Python at scale.\n\n"
            + "SKILLS\n"
            + "sklearn, k8s, Python\n";

        Map<String, Object> job = new LinkedHashMap<>();
        job.put("id", "test-role");
        job.put("company", "Test Co");
        job.put("title", "ML Engineer");
        job.put("seniority", "Senior");
        job.put("domain", "Search");
        job.put("description", "We need scikit-learn and Kubernetes for ranking work.");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resumeText", resume);
        body.put("resumeName", "alex.txt");
        body.put("job", job);

        mockMvc.perform(post("/api/edit-resume/auto")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.verdict").value("edited"))
            .andExpect(jsonPath("$.needsEditing").value(true))
            .andExpect(jsonPath("$.editedResume", containsString("[scikit-learn]")))
            .andExpect(jsonPath("$.cleanResume", containsString("Kubernetes")))
            .andExpect(jsonPath("$.changes").isArray());
    }

    @Test
    void generateDocxEndpointReturnsAWordDocument() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resumeText", "Alex Doe\nalex@example.com\n\nSKILLS\nPython, Kubernetes\n");
        body.put("resumeName", "alex.docx");

        mockMvc.perform(post("/api/generate-docx")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type",
                containsString("wordprocessingml.document")));
    }
}
