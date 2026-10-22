package com.jobagentic.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The posting being applied to. Every field except the description is optional:
 * someone pasting a role from a site often has a title and a body but no
 * structured seniority or salary, and refusing that input would be refusing the
 * common case.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobPosting {

    @Size(max = 255, message = "Job id is too long")
    private String id;

    @Size(max = 255, message = "Company is too long")
    private String company;

    @Size(max = 255, message = "Title is too long")
    private String title;

    @Size(max = 255, message = "Location is too long")
    private String location;

    @Size(max = 64, message = "Type is too long")
    private String type;

    @Size(max = 64, message = "Seniority is too long")
    private String seniority;

    @Size(max = 255, message = "Domain is too long")
    private String domain;

    @Size(max = 64, message = "Posted date is too long")
    private String posted;

    @Size(max = 255, message = "Salary is too long")
    private String salary;

    @NotBlank(message = "Job description is required")
    @Size(max = 100_000, message = "Job description is too long (limit 100,000 characters)")
    private String description;
}
