package com.jobagentic.repository;

import com.jobagentic.model.SourcedJobReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** The account-scoped "this posting looks closed" reports. */
@Repository
public interface SourcedJobReportRepository extends JpaRepository<SourcedJobReport, Long> {

    boolean existsBySourcedJobIdAndUserId(Long sourcedJobId, Long userId);

    Optional<SourcedJobReport> findBySourcedJobIdAndUserId(Long sourcedJobId, Long userId);

    void deleteBySourcedJobIdAndUserId(Long sourcedJobId, Long userId);
}
