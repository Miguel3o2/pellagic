package com.jobagentic.service;

import com.jobagentic.dto.ImportTrackedJobsRequest;
import com.jobagentic.dto.ImportTrackedJobsResponse;
import com.jobagentic.dto.SaveTrackedJobRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Batch import for roles found outside Pelagic.
 *
 * <p>This service deliberately does not open one transaction around the whole
 * batch. Each row goes through {@link TrackedJobService#save}, which is the same
 * path a single save uses and owns its own transaction. One malformed row must
 * not roll back the other 199, and the tracker's cap and duplicate rules must
 * still apply row by row.
 */
@Service
public class TrackedJobImportService {

    private final TrackedJobService trackedJobService;

    public TrackedJobImportService(TrackedJobService trackedJobService) {
        this.trackedJobService = trackedJobService;
    }

    public ImportTrackedJobsResponse importJobs(Long userId, ImportTrackedJobsRequest request) {
        String fallbackSource = request.getSource();
        List<String> errors = new ArrayList<>();
        int created = 0;
        int updated = 0;
        int failed = 0;
        int index = 0;

        for (SaveTrackedJobRequest job : request.getJobs()) {
            index++;
            if (job == null) {
                failed++;
                errors.add("Row " + index + ": the role was empty.");
                continue;
            }
            try {
                if (job.getSource() == null || job.getSource().isBlank()) {
                    job.setSource(fallbackSource);
                }
                TrackedJobService.Saved saved = trackedJobService.save(userId, job);
                if (saved.created()) {
                    created++;
                } else {
                    updated++;
                }
            } catch (RuntimeException error) {
                failed++;
                String label = job.getJobTitle() == null || job.getJobTitle().isBlank()
                    ? "Row " + index
                    : job.getJobTitle();
                String message = error.getMessage() == null ? "could not be saved" : error.getMessage();
                errors.add(label + ": " + message);
            }
        }

        return ImportTrackedJobsResponse.builder()
            .total(request.getJobs().size())
            .created(created)
            .updated(updated)
            .failed(failed)
            .errors(errors)
            .build();
    }
}
