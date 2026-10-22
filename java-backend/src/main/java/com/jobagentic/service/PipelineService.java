package com.jobagentic.service;

import com.jobagentic.dto.PipelinePlan;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.repository.TrackedJobRepository;
import com.jobagentic.util.Timestamps;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * The plan for one account.
 *
 * <p>A thin seam over {@link PipelinePlanner}, and deliberately nothing more.
 * The planner is a pure function of the rows and the clock, so it is tested
 * without a database or a Spring context; this is the part that reads the rows
 * and supplies the clock, which is the only part that needs either.
 */
@Service
public class PipelineService {

    private final TrackedJobRepository repository;

    public PipelineService(TrackedJobRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public PipelinePlan plan(Long userId) {
        List<TrackedJob> jobs = repository.findByUserIdOrderByUpdatedAtDescIdDesc(userId);
        return PipelinePlanner.plan(jobs, Timestamps.now());
    }
}
